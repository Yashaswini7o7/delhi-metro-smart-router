package com.metro.api;

import com.metro.algo.RouteMode;
import com.metro.api.dto.Dtos.RouteResponse;
import com.metro.api.dto.Dtos.StationDto;
import com.metro.fare.FareCalculator.FareQuote;
import com.metro.service.RoutePlanner;
import com.metro.service.RoutePlanner.Plan;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class RouteController {

    private final RoutePlanner planner;
    private final RouteMapper mapper;
    private final Clock clock;

    public RouteController(RoutePlanner planner, RouteMapper mapper, Clock clock) {
        this.planner = planner;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** GET /api/v1/stations - all stations, alphabetical. */
    @GetMapping("/stations")
    public List<StationDto> stations() {
        return planner.stations().stream()
                .map(RouteMapper::toDto)
                .sorted(Comparator.comparing(StationDto::name))
                .toList();
    }

    /** GET /api/v1/route?from=Hauz Khas&to=Rajiv Chowk&mode=FASTEST&at=2026-12-01T09:00 */
    @GetMapping("/route")
    public RouteResponse route(@RequestParam String from,
                               @RequestParam String to,
                               @RequestParam(defaultValue = "FASTEST") RouteMode mode,
                               @RequestParam(required = false)
                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime at) {
        Plan plan = planner.plan(from, to, mode, at == null ? LocalDateTime.now(clock) : at);
        return mapper.toResponse(plan);
    }

    /** GET /api/v1/route/compare - same trip under every routing mode, for side-by-side trade-offs. */
    @GetMapping("/route/compare")
    public Map<String, RouteResponse> compare(@RequestParam String from,
                                              @RequestParam String to,
                                              @RequestParam(required = false)
                                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime at) {
        Map<String, RouteResponse> out = new LinkedHashMap<>();
        planner.compareAll(from, to, at == null ? LocalDateTime.now(clock) : at)
                .forEach((mode, plan) -> out.put(mode.name(), mapper.toResponse(plan)));
        return out;
    }

    /** GET /api/v1/fare?from=..&to=.. - just the fare (what the original console app did). */
    @GetMapping("/fare")
    public FareQuote fare(@RequestParam String from, @RequestParam String to,
                          @RequestParam(required = false)
                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime at) {
        return planner.plan(from, to, RouteMode.SHORTEST, at == null ? LocalDateTime.now(clock) : at).fare();
    }
}
