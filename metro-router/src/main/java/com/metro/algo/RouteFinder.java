package com.metro.algo;

import com.metro.domain.Connection;
import com.metro.domain.Line;
import com.metro.domain.MetroGraph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Multi-objective shortest path over the metro graph.
 *
 * KEY IDEA - "state-space" Dijkstra:
 * Plain Dijkstra on stations can't count interchanges, because arriving at
 * Rajiv Chowk on the Yellow line and on the Blue line look identical.
 * So the search state is (station, line I'm currently on). Moving along an
 * edge of a different line than the current one = an interchange, and we can
 * charge a penalty for it.
 *
 * State space size = sum over stations of (#lines at that station) ~ V + #interchanges,
 * so complexity stays O((V + E) log V) with a binary heap.
 *
 * Uses "lazy deletion": instead of decrease-key, we push a new heap entry when
 * we find a cheaper cost and skip stale entries when they are polled.
 */
public final class RouteFinder {

    private static final double FEWEST_INTERCHANGE_WEIGHT = 10_000.0;
    private static final double TIE_BREAK = 1e-6;

    private final MetroGraph graph;
    private final TravelTimeModel timeModel;
    private final double crowdWeight;

    public RouteFinder(MetroGraph graph, TravelTimeModel timeModel, double crowdWeight) {
        this.graph = graph;
        this.timeModel = timeModel;
        this.crowdWeight = crowdWeight;
    }

    private record State(String stationId, Line line) {
    }

    private record Entry(State state, double cost) {
    }

    /**
     * @param crowdLevels station id -> predicted crowd level in [0, 1]; only used for LEAST_CROWDED
     *                    (may be empty for other modes)
     */
    public Optional<Route> find(String fromId, String toId, RouteMode mode, Map<String, Double> crowdLevels) {
        if (graph.station(fromId).isEmpty() || graph.station(toId).isEmpty()) {
            throw new IllegalArgumentException("Unknown station id");
        }
        if (fromId.equals(toId)) {
            throw new IllegalArgumentException("Source and destination are the same station");
        }
        Map<String, Double> crowd = crowdLevels == null ? Map.of() : crowdLevels;

        Map<State, Double> best = new HashMap<>();
        Map<State, State> prevState = new HashMap<>();
        Map<State, Connection> prevEdge = new HashMap<>();
        MinHeap<Entry> heap = new MinHeap<>((a, b) -> Double.compare(a.cost(), b.cost()));

        State start = new State(fromId, null);
        best.put(start, 0.0);
        heap.add(new Entry(start, 0.0));

        State reached = null;
        while (!heap.isEmpty()) {
            Entry e = heap.poll();
            State cur = e.state();
            if (e.cost() > best.getOrDefault(cur, Double.POSITIVE_INFINITY)) {
                continue; // stale entry (lazy deletion)
            }
            if (cur.stationId().equals(toId)) {
                reached = cur; // first time we pop the target its cost is final
                break;
            }
            for (Connection c : graph.neighbours(cur.stationId())) {
                boolean interchange = cur.line() != null && cur.line() != c.line();
                double step = edgeCost(c, mode, crowd)
                        + (interchange ? interchangeCost(cur.stationId(), mode, crowd) : 0.0);
                State next = new State(c.toId(), c.line());
                double newCost = e.cost() + step;
                if (newCost < best.getOrDefault(next, Double.POSITIVE_INFINITY)) {
                    best.put(next, newCost);
                    prevState.put(next, cur);
                    prevEdge.put(next, c);
                    heap.add(new Entry(next, newCost));
                }
            }
        }
        if (reached == null) {
            return Optional.empty();
        }

        List<Connection> path = new ArrayList<>();
        for (State s = reached; prevEdge.containsKey(s); s = prevState.get(s)) {
            path.add(prevEdge.get(s));
        }
        Collections.reverse(path);
        return Optional.of(buildRoute(path, mode, crowd));
    }

    private double edgeCost(Connection c, RouteMode mode, Map<String, Double> crowd) {
        return switch (mode) {
            case SHORTEST -> c.distanceKm();
            case FASTEST, FEWEST_INTERCHANGES -> timeModel.minutes(c);
            case LEAST_CROWDED -> timeModel.minutes(c) * (1.0 + crowdWeight * crowd.getOrDefault(c.toId(), 0.0));
        };
    }

    private double interchangeCost(String stationId, RouteMode mode, Map<String, Double> crowd) {
        return switch (mode) {
            case SHORTEST -> TIE_BREAK; // prefer fewer changes only when distances tie
            case FASTEST -> timeModel.interchangePenaltyMinutes();
            case FEWEST_INTERCHANGES -> FEWEST_INTERCHANGE_WEIGHT;
            case LEAST_CROWDED -> timeModel.interchangePenaltyMinutes()
                    * (1.0 + crowdWeight * crowd.getOrDefault(stationId, 0.0));
        };
    }

    private Route buildRoute(List<Connection> path, RouteMode mode, Map<String, Double> crowd) {
        List<Leg> legs = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        Line curLine = null;
        double legDist = 0;
        double legMin = 0;
        double totalDist = 0;
        double totalMin = 0;

        for (Connection c : path) {
            if (curLine != null && c.line() != curLine) {
                legs.add(new Leg(curLine, ids, legDist, legMin));
                ids = new ArrayList<>();
                legDist = 0;
                legMin = 0;
                totalMin += timeModel.interchangePenaltyMinutes();
            }
            if (ids.isEmpty()) {
                ids.add(c.fromId());
            }
            ids.add(c.toId());
            curLine = c.line();
            double m = timeModel.minutes(c);
            legDist += c.distanceKm();
            legMin += m;
            totalDist += c.distanceKm();
            totalMin += m;
        }
        legs.add(new Leg(curLine, ids, legDist, legMin));

        Double avgCrowd = null;
        if (!crowd.isEmpty()) {
            Route tmp = new Route(mode, legs, totalDist, totalMin, legs.size() - 1, null);
            avgCrowd = tmp.stationIds().stream().mapToDouble(id -> crowd.getOrDefault(id, 0.0)).average().orElse(0);
        }
        return new Route(mode, legs, round(totalDist, 2), round(totalMin, 1), legs.size() - 1,
                avgCrowd == null ? null : round(avgCrowd, 3));
    }

    private static double round(double v, int places) {
        double f = Math.pow(10, places);
        return Math.round(v * f) / f;
    }
}
