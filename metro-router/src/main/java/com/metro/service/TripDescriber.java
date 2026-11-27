package com.metro.service;

import com.metro.algo.Leg;
import com.metro.algo.Route;
import com.metro.domain.Connection;
import com.metro.domain.Line;
import com.metro.domain.MetroGraph;
import com.metro.domain.Station;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns a Route into commuter-friendly directions:
 *   "Board the Yellow Line at Hauz Khas towards Millennium City Centre Gurugram ..."
 *
 * Deliberately template-based (not LLM-generated): directions must be exactly
 * right, and templates can't hallucinate a platform or a station.
 */
public final class TripDescriber {

    private final MetroGraph graph;

    public TripDescriber(MetroGraph graph) {
        this.graph = graph;
    }

    public List<String> steps(Route route) {
        List<String> steps = new ArrayList<>();
        List<Leg> legs = route.legs();
        for (int i = 0; i < legs.size(); i++) {
            Leg leg = legs.get(i);
            String verb = i == 0 ? "Board" : "Change to";
            String towards = terminalTowards(leg);
            steps.add(String.format(Locale.ROOT, "%s the %s at %s towards %s; ride %d stop%s to %s (~%.0f min)",
                    verb, leg.line().displayName(), name(leg.boardAt()), towards,
                    leg.stops(), leg.stops() == 1 ? "" : "s", name(leg.alightAt()), leg.minutes()));
        }
        return steps;
    }

    public String summary(Route route, int fareInr) {
        String changes = route.interchanges() == 0 ? "no interchanges"
                : route.interchanges() + " interchange" + (route.interchanges() == 1 ? "" : "s");
        String crowd = route.avgCrowdLevel() == null ? ""
                : String.format(Locale.ROOT, ", predicted crowding %s", crowdLabel(route.avgCrowdLevel()));
        return String.format(Locale.ROOT, "About %.0f min, %.1f km, %s, fare Rs %d%s.",
                route.estimatedMinutes(), route.distanceKm(), changes, fareInr, crowd);
    }

    public static String crowdLabel(double level) {
        if (level < 0.35) {
            return "LOW";
        }
        return level < 0.65 ? "MODERATE" : "HIGH";
    }

    /**
     * Platform signs show the line's terminal station, so we walk along the line
     * in the direction of travel until there's no further station on that line.
     */
    String terminalTowards(Leg leg) {
        List<String> ids = leg.stationIds();
        String prev = ids.get(ids.size() - 2);
        String cur = ids.get(ids.size() - 1);
        Line line = leg.line();
        int guard = 0;
        while (guard++ < graph.stationCount()) {
            String next = null;
            for (Connection c : graph.neighbours(cur)) {
                if (c.line() == line && !c.toId().equals(prev)) {
                    next = c.toId();
                    break;
                }
            }
            if (next == null) {
                break;
            }
            prev = cur;
            cur = next;
        }
        return name(cur);
    }

    private String name(String id) {
        return graph.station(id).map(Station::name).orElse(id);
    }
}
