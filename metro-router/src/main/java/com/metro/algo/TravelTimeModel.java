package com.metro.algo;

import com.metro.domain.Connection;

/**
 * Converts distance into estimated minutes.
 *
 * time(edge) = distance / lineSpeed * 60 + dwell time at the next station
 * An interchange adds a fixed penalty (walking between platforms + waiting).
 */
public record TravelTimeModel(double dwellMinutes, double interchangePenaltyMinutes) {

    public static TravelTimeModel defaults() {
        return new TravelTimeModel(0.5, 5.0);
    }

    public double minutes(Connection c) {
        return c.distanceKm() / c.line().avgSpeedKmph() * 60.0 + dwellMinutes;
    }
}
