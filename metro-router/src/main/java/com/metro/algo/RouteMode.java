package com.metro.algo;

/**
 * What the commuter wants to optimise. Same graph, same algorithm - only the
 * cost function changes. (A favourite interview point: "how would you add a
 * new routing preference?" -> add a mode, don't rewrite Dijkstra.)
 */
public enum RouteMode {
    /** Minimise kilometres travelled (this is also what fare is based on). */
    SHORTEST,
    /** Minimise estimated minutes, counting a time penalty per interchange. */
    FASTEST,
    /** Minimise number of line changes first, then time. */
    FEWEST_INTERCHANGES,
    /** Minimise time weighted by predicted crowding at stations you pass through. */
    LEAST_CROWDED
}
