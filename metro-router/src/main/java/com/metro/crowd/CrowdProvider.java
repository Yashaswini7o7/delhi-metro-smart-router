package com.metro.crowd;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;

/**
 * Source of predicted crowd levels (0 = empty, 1 = as busy as that station ever gets).
 * Two implementations: the ML forecasting service over HTTP, and a heuristic fallback.
 * Coding to an interface is what lets the router keep working when the ML service is down.
 */
public interface CrowdProvider {

    /** Crowd levels plus a label saying where they came from (shown in API responses). */
    record CrowdForecast(Map<String, Double> levels, String source) {
        public CrowdForecast {
            levels = Map.copyOf(levels);
        }
    }

    CrowdForecast forecast(Collection<String> stationIds, LocalDateTime at);
}
