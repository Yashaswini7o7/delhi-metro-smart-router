package com.metro.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

/**
 * Undirected metro network stored as an adjacency list.
 *
 * Adjacency list (not matrix) because the metro graph is very sparse:
 * ~130 stations but each has only 2-6 neighbours. Matrix = O(V^2) memory,
 * list = O(V + E).
 */
public final class MetroGraph {

    private final Map<String, Station> stations;
    private final Map<String, List<Connection>> adjacency;

    public MetroGraph(Collection<Station> stationList, Collection<Connection> connections) {
        Map<String, Station> byId = new LinkedHashMap<>();
        for (Station s : stationList) {
            if (byId.put(s.id(), s) != null) {
                throw new IllegalArgumentException("Duplicate station id: " + s.id());
            }
        }
        Map<String, List<Connection>> adj = new HashMap<>();
        byId.keySet().forEach(id -> adj.put(id, new ArrayList<>()));
        for (Connection c : connections) {
            requireStation(byId, c.fromId());
            requireStation(byId, c.toId());
            adj.get(c.fromId()).add(c);
            adj.get(c.toId()).add(c.reversed());
        }
        adj.replaceAll((k, v) -> List.copyOf(v));
        this.stations = Collections.unmodifiableMap(byId);
        this.adjacency = Collections.unmodifiableMap(adj);
    }

    private static void requireStation(Map<String, Station> byId, String id) {
        if (!byId.containsKey(id)) {
            throw new IllegalArgumentException("Connection references unknown station: " + id);
        }
    }

    public Optional<Station> station(String id) {
        return Optional.ofNullable(stations.get(id));
    }

    public Collection<Station> stations() {
        return stations.values();
    }

    public List<Connection> neighbours(String stationId) {
        return adjacency.getOrDefault(stationId, List.of());
    }

    public int stationCount() {
        return stations.size();
    }

    public int edgeCount() {
        return adjacency.values().stream().mapToInt(List::size).sum() / 2;
    }

    /**
     * Breadth-first search from any station; if it reaches every station, the network
     * is connected. Used as a data-quality check at startup: a typo in the CSV would
     * otherwise create an unreachable "island" and routes would silently fail.
     */
    public Set<String> unreachableFrom(String startId) {
        Set<String> seen = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(startId);
        seen.add(startId);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            for (Connection c : neighbours(cur)) {
                if (seen.add(c.toId())) {
                    queue.add(c.toId());
                }
            }
        }
        Set<String> missing = new HashSet<>(stations.keySet());
        missing.removeAll(seen);
        return missing;
    }
}
