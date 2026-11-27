package com.metro.domain;

/**
 * A directed edge between two adjacent stations on one line.
 * The graph stores each physical track segment as two Connections (one per direction).
 */
public record Connection(String fromId, String toId, Line line, double distanceKm) {

    public Connection {
        if (distanceKm <= 0) {
            throw new IllegalArgumentException("Distance must be positive: " + fromId + " -> " + toId);
        }
    }

    public Connection reversed() {
        return new Connection(toId, fromId, line, distanceKm);
    }
}
