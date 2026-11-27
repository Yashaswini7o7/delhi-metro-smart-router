package com.metro.crowd;

import com.metro.domain.MetroGraph;
import com.metro.domain.Station;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Rule-based fallback: crowd = time-of-day profile x station-type multiplier.
 * Not ML - this is the BASELINE the ML model must beat, and the safety net
 * when the forecasting service is unavailable.
 */
public final class HeuristicCrowdProvider implements CrowdProvider {

    private final MetroGraph graph;

    public HeuristicCrowdProvider(MetroGraph graph) {
        this.graph = graph;
    }

    @Override
    public CrowdForecast forecast(Collection<String> stationIds, LocalDateTime at) {
        double timeFactor = timeOfDayFactor(at);
        Map<String, Double> out = new HashMap<>();
        for (String id : stationIds) {
            Station s = graph.station(id).orElse(null);
            if (s == null) {
                continue;
            }
            double typeFactor = switch (s.category()) {
                case "OFFICE", "TRANSPORT_HUB" -> 1.0;
                case "MARKET" -> 0.85;
                case "EDUCATION" -> 0.7;
                case "AIRPORT" -> 0.5;
                default -> 0.6;
            };
            if (s.isInterchange()) {
                typeFactor = Math.min(1.0, typeFactor + 0.2);
            }
            out.put(id, Math.max(0.0, Math.min(1.0, timeFactor * typeFactor)));
        }
        return new CrowdForecast(out, "heuristic");
    }

    static double timeOfDayFactor(LocalDateTime at) {
        boolean weekend = at.getDayOfWeek() == DayOfWeek.SATURDAY || at.getDayOfWeek() == DayOfWeek.SUNDAY;
        int h = at.getHour();
        double f;
        if (h < 6) {
            f = 0.05;
        } else if (h <= 7) {
            f = 0.4;
        } else if (h <= 10) {
            f = 1.0;  // morning peak
        } else if (h <= 16) {
            f = 0.55;
        } else if (h <= 20) {
            f = 0.95; // evening peak
        } else {
            f = 0.3;
        }
        return weekend ? f * 0.6 : f;
    }
}
