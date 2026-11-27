package com.metro.domain;

/**
 * A metro line. Average speed includes acceleration/braking between stations,
 * which is why it's much lower than the train's top speed.
 */
public enum Line {
    YELLOW("Yellow Line", 34.0),
    BLUE("Blue Line", 34.0),
    VIOLET("Violet Line", 34.0),
    PINK("Pink Line", 34.0),
    MAGENTA("Magenta Line", 34.0),
    RED("Red Line", 32.0),
    AIRPORT_EXPRESS("Airport Express Line", 55.0);

    private final String displayName;
    private final double avgSpeedKmph;

    Line(String displayName, double avgSpeedKmph) {
        this.displayName = displayName;
        this.avgSpeedKmph = avgSpeedKmph;
    }

    public String displayName() {
        return displayName;
    }

    public double avgSpeedKmph() {
        return avgSpeedKmph;
    }
}
