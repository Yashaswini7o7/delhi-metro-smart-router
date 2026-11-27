package com.metro.api;

import com.metro.algo.Leg;
import com.metro.algo.Route;
import com.metro.api.dto.Dtos.LegDto;
import com.metro.api.dto.Dtos.RouteResponse;
import com.metro.api.dto.Dtos.StationDto;
import com.metro.domain.Line;
import com.metro.domain.MetroGraph;
import com.metro.domain.Station;
import com.metro.service.RoutePlanner.Plan;
import com.metro.service.TripDescriber;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RouteMapper {

    private final MetroGraph graph;
    private final TripDescriber describer;

    public RouteMapper(MetroGraph graph, TripDescriber describer) {
        this.graph = graph;
        this.describer = describer;
    }

    public RouteResponse toResponse(Plan p) {
        Route r = p.route();
        List<LegDto> legs = r.legs().stream().map(this::toLeg).toList();
        return new RouteResponse(
                p.from().name(), p.to().name(), r.mode().name(),
                r.distanceKm(), r.estimatedMinutes(), r.interchanges(),
                p.fare().fareInr(), p.fare().slab(), p.fare().notes(),
                r.avgCrowdLevel(),
                r.avgCrowdLevel() == null ? null : TripDescriber.crowdLabel(r.avgCrowdLevel()),
                p.crowdSource(),
                describer.summary(r, p.fare().fareInr()),
                describer.steps(r),
                legs);
    }

    private LegDto toLeg(Leg leg) {
        List<String> names = leg.stationIds().stream().map(this::name).toList();
        return new LegDto(leg.line().displayName(), name(leg.boardAt()), name(leg.alightAt()),
                leg.stops(), names, Math.round(leg.distanceKm() * 100) / 100.0,
                Math.round(leg.minutes() * 10) / 10.0);
    }

    public static StationDto toDto(Station s) {
        return new StationDto(s.id(), s.name(), s.category(),
                s.lines().stream().map(Line::displayName).sorted().toList(), s.isInterchange());
    }

    private String name(String id) {
        return graph.station(id).map(Station::name).orElse(id);
    }
}
