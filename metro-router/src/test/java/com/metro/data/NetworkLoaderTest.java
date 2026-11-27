package com.metro.data;

import com.metro.domain.MetroGraph;
import com.metro.domain.Station;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkLoaderTest {

    private static InputStream csv(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void realNetworkLoadsAndIsConnected() {
        MetroGraph g = NetworkLoader.loadFromClasspath();
        assertTrue(g.stationCount() > 100);
        assertTrue(g.unreachableFrom("RAJIV_CHOWK").isEmpty());
        assertTrue(g.station("KASHMERE_GATE").map(Station::isInterchange).orElse(false));
    }

    @Test
    void disconnectedNetworkIsRejected() {
        String stations = "id,name,category,lines\nA,A,OFFICE,RED\nB,B,OFFICE,RED\nC,C,OFFICE,BLUE\n";
        String conns = "from_id,to_id,line,distance_km\nA,B,RED,1.0\n";
        assertThrows(IllegalStateException.class, () -> NetworkLoader.load(csv(stations), csv(conns)));
    }

    @Test
    void unknownStationInConnectionIsRejected() {
        String stations = "id,name,category,lines\nA,A,OFFICE,RED\n";
        String conns = "from_id,to_id,line,distance_km\nA,Z,RED,1.0\n";
        assertThrows(IllegalArgumentException.class, () -> NetworkLoader.load(csv(stations), csv(conns)));
    }

    @Test
    void edgeCountMatchesCsv() {
        MetroGraph g = NetworkLoader.load(
                csv("id,name,category,lines\nA,A,OFFICE,RED\nB,B,OFFICE,RED\n"),
                csv("from_id,to_id,line,distance_km\nA,B,RED,1.2\n"));
        assertEquals(1, g.edgeCount());
        assertEquals(1, g.neighbours("B").size());
    }
}
