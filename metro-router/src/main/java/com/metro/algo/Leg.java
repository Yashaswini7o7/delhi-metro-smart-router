package com.metro.algo;

import com.metro.domain.Line;

import java.util.List;

/** A continuous ride on one line, from boarding station to alighting station (inclusive). */
public record Leg(Line line, List<String> stationIds, double distanceKm, double minutes) {

    public Leg {
        stationIds = List.copyOf(stationIds);
    }

    public String boardAt() {
        return stationIds.get(0);
    }

    public String alightAt() {
        return stationIds.get(stationIds.size() - 1);
    }

    public int stops() {
        return stationIds.size() - 1;
    }
}
