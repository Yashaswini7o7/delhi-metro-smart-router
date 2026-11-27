package com.metro.algo;

import com.metro.data.NetworkLoader;
import com.metro.domain.Connection;
import com.metro.domain.Line;
import com.metro.domain.MetroGraph;
import com.metro.domain.Station;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteFinderTest {

    private static final MetroGraph REAL = NetworkLoader.loadFromClasspath();
    private final RouteFinder realFinder = new RouteFinder(REAL, TravelTimeModel.defaults(), 1.5);

    /**
     * Toy network where the modes genuinely disagree:
     *
     *   A --(RED 1km)-- B --(BLUE 1km)-- C          short but needs a line change at B
     *   A --(GREEN 2.5km)--------------- C          longer but direct
     */
    private static MetroGraph toyGraph() {
        return new MetroGraph(
                List.of(new Station("A", "A", "RESIDENTIAL", Set.of(Line.RED, Line.PINK)),
                        new Station("B", "B", "RESIDENTIAL", Set.of(Line.RED, Line.BLUE)),
                        new Station("C", "C", "OFFICE", Set.of(Line.BLUE, Line.PINK))),
                List.of(new Connection("A", "B", Line.RED, 1.0),
                        new Connection("B", "C", Line.BLUE, 1.0),
                        new Connection("A", "C", Line.PINK, 2.5)));
    }

    @Test
    void shortestTakesFewerKilometresEvenWithAnInterchange() {
        RouteFinder f = new RouteFinder(toyGraph(), TravelTimeModel.defaults(), 1.5);
        Route r = f.find("A", "C", RouteMode.SHORTEST, Map.of()).orElseThrow();
        assertEquals(2.0, r.distanceKm(), 1e-9);
        assertEquals(1, r.interchanges());
    }

    @Test
    void fastestAvoidsInterchangeWhenPenaltyOutweighsDistance() {
        // 1 extra km is ~2 min; a 5 min interchange penalty makes the direct line faster
        RouteFinder f = new RouteFinder(toyGraph(), TravelTimeModel.defaults(), 1.5);
        Route r = f.find("A", "C", RouteMode.FASTEST, Map.of()).orElseThrow();
        assertEquals(0, r.interchanges());
        assertEquals(Line.PINK, r.legs().get(0).line());
    }

    @Test
    void leastCrowdedAvoidsACrowdedStation() {
        RouteFinder f = new RouteFinder(toyGraph(), new TravelTimeModel(0.5, 0.0), 5.0);
        Route crowdedB = f.find("A", "C", RouteMode.LEAST_CROWDED, Map.of("B", 1.0)).orElseThrow();
        assertEquals(List.of("A", "C"), crowdedB.stationIds());
    }

    @Test
    void realNetworkSameLineTripHasNoInterchange() {
        Route r = realFinder.find("HAUZ_KHAS", "RAJIV_CHOWK", RouteMode.FASTEST, Map.of()).orElseThrow();
        assertEquals(0, r.interchanges());
        assertEquals(Line.YELLOW, r.legs().get(0).line());
        assertEquals("HAUZ_KHAS", r.stationIds().get(0));
        assertEquals("RAJIV_CHOWK", r.stationIds().get(r.stationIds().size() - 1));
    }

    @Test
    void realNetworkCrossTownTripChangesLines() {
        Route r = realFinder.find("VISHWAVIDYALAYA", "NEHRU_PLACE", RouteMode.FASTEST, Map.of()).orElseThrow();
        assertTrue(r.interchanges() >= 1);
        assertTrue(r.estimatedMinutes() > 0);
    }

    @Test
    void fewestInterchangesNeverUsesMoreChangesThanFastest() {
        List<String> ids = REAL.stations().stream().map(Station::id).toList();
        for (int i = 0; i < ids.size(); i += 7) {
            for (int j = 3; j < ids.size(); j += 11) {
                if (i == j) {
                    continue;
                }
                int fastest = realFinder.find(ids.get(i), ids.get(j), RouteMode.FASTEST, Map.of())
                        .orElseThrow().interchanges();
                int fewest = realFinder.find(ids.get(i), ids.get(j), RouteMode.FEWEST_INTERCHANGES, Map.of())
                        .orElseThrow().interchanges();
                assertTrue(fewest <= fastest, ids.get(i) + " -> " + ids.get(j));
            }
        }
    }

    @Test
    void sameSourceAndDestinationIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> realFinder.find("SAKET", "SAKET", RouteMode.FASTEST, Map.of()));
    }

    @Test
    void benchmarkRouteQueries() {
        List<String> ids = REAL.stations().stream().map(Station::id).toList();
        // warm-up so the JVM has compiled the code before timing
        for (int i = 0; i < 2_000; i++) {
            realFinder.find(ids.get(i % ids.size()), ids.get((i * 7 + 3) % ids.size()) , RouteMode.FASTEST, Map.of());
        }
        int n = 0;
        long start = System.nanoTime();
        for (int i = 0; i < ids.size(); i++) {
            for (int j = 0; j < ids.size(); j += 5) {
                if (i != j) {
                    realFinder.find(ids.get(i), ids.get(j), RouteMode.FASTEST, Map.of());
                    n++;
                }
            }
        }
        double avgMs = (System.nanoTime() - start) / 1e6 / n;
        System.out.printf("%d route queries, average %.3f ms each%n", n, avgMs);
    }
}
