package com.metro.domain;

import java.util.Set;

/**
 * A node in the metro graph.
 *
 * @param id       stable machine id, e.g. RAJIV_CHOWK
 * @param name     human-readable name, e.g. "Rajiv Chowk"
 * @param category what kind of area it serves (OFFICE, MARKET, ...) - used for crowd heuristics
 * @param lines    lines that stop here; more than one means it's an interchange
 */
public record Station(String id, String name, String category, Set<Line> lines) {

    public Station {
        lines = Set.copyOf(lines);
    }

    public boolean isInterchange() {
        return lines.size() > 1;
    }
}
