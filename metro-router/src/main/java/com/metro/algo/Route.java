package com.metro.algo;

import java.util.ArrayList;
import java.util.List;

/**
 * Result of a route search.
 *
 * @param avgCrowdLevel average predicted crowd level (0-1) over stations on the route,
 *                      or null when no crowd data was used
 */
public record Route(RouteMode mode,
                    List<Leg> legs,
                    double distanceKm,
                    double estimatedMinutes,
                    int interchanges,
                    Double avgCrowdLevel) {

    public Route {
        legs = List.copyOf(legs);
    }

    /** All stations in travel order, without repeating interchange stations. */
    public List<String> stationIds() {
        List<String> out = new ArrayList<>();
        for (Leg leg : legs) {
            for (String id : leg.stationIds()) {
                if (out.isEmpty() || !out.get(out.size() - 1).equals(id)) {
                    out.add(id);
                }
            }
        }
        return out;
    }
}
