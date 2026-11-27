package com.metro.service;

import com.metro.ai.StationMatcher;
import com.metro.algo.Route;
import com.metro.algo.RouteFinder;
import com.metro.algo.RouteMode;
import com.metro.crowd.CrowdProvider;
import com.metro.crowd.CrowdProvider.CrowdForecast;
import com.metro.domain.Line;
import com.metro.domain.MetroGraph;
import com.metro.domain.Station;
import com.metro.fare.FareCalculator;
import com.metro.fare.FareCalculator.FareQuote;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Orchestrates one trip request: resolve station names -> fetch crowd forecast
 * (only if needed) -> run the route search -> price it.
 * Plain Java (no Spring annotations) so it's trivially unit-testable.
 */
public final class RoutePlanner {

    public record Plan(Station from, Station to, Route route, FareQuote fare, String crowdSource) {
    }

    private final MetroGraph graph;
    private final RouteFinder finder;
    private final FareCalculator fares;
    private final CrowdProvider crowd;
    private final StationMatcher matcher;

    public RoutePlanner(MetroGraph graph, RouteFinder finder, FareCalculator fares,
                        CrowdProvider crowd, StationMatcher matcher) {
        this.graph = graph;
        this.finder = finder;
        this.fares = fares;
        this.crowd = crowd;
        this.matcher = matcher;
    }

    public Station resolve(String query) {
        StationMatcher.MatchResult r = matcher.match(query);
        return r.station().orElseThrow(() -> new StationNotFoundException(query, r.suggestions()));
    }

    public Plan plan(String fromQuery, String toQuery, RouteMode mode, LocalDateTime at) {
        Station from = resolve(fromQuery);
        Station to = resolve(toQuery);
        CrowdForecast forecast = mode == RouteMode.LEAST_CROWDED
                ? crowd.forecast(graph.stations().stream().map(Station::id).toList(), at)
                : null;
        return buildPlan(from, to, mode, at, forecast);
    }

    /** Same trip under every mode - shows the trade-offs side by side. */
    public Map<RouteMode, Plan> compareAll(String fromQuery, String toQuery, LocalDateTime at) {
        Station from = resolve(fromQuery);
        Station to = resolve(toQuery);
        CrowdForecast forecast = crowd.forecast(graph.stations().stream().map(Station::id).toList(), at);
        Map<RouteMode, Plan> out = new EnumMap<>(RouteMode.class);
        for (RouteMode m : RouteMode.values()) {
            out.put(m, buildPlan(from, to, m, at, forecast));
        }
        return out;
    }

    private Plan buildPlan(Station from, Station to, RouteMode mode, LocalDateTime at, CrowdForecast forecast) {
        Map<String, Double> levels = forecast == null ? Map.of() : forecast.levels();
        Route route = finder.find(from.id(), to.id(), mode, levels)
                .orElseThrow(() -> new IllegalStateException("No route between " + from.name() + " and " + to.name()));

        // DMRC charges on the shortest distance, regardless of the route actually taken
        Route shortest = mode == RouteMode.SHORTEST ? route
                : finder.find(from.id(), to.id(), RouteMode.SHORTEST, Map.of()).orElse(route);
        boolean airportExpress = route.legs().stream().anyMatch(l -> l.line() == Line.AIRPORT_EXPRESS);
        FareQuote fare = fares.quote(shortest.distanceKm(), at.toLocalDate(), airportExpress);

        return new Plan(from, to, route, fare, forecast == null ? null : forecast.source());
    }

    public List<Station> stations() {
        return graph.stations().stream().toList();
    }
}
