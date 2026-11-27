package com.metro.data;

import com.metro.domain.Connection;
import com.metro.domain.Line;
import com.metro.domain.MetroGraph;
import com.metro.domain.Station;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Reads stations.csv and connections.csv (produced by scripts/build_network.py)
 * and builds a validated MetroGraph.
 *
 * Deliberately dependency-free CSV parsing: our files have no quoted commas.
 */
public final class NetworkLoader {

    private NetworkLoader() {
    }

    public static MetroGraph load(InputStream stationsCsv, InputStream connectionsCsv) {
        List<Station> stations = readStations(stationsCsv);
        List<Connection> connections = readConnections(connectionsCsv);
        MetroGraph graph = new MetroGraph(stations, connections);

        String anyStation = stations.get(0).id();
        Set<String> islands = graph.unreachableFrom(anyStation);
        if (!islands.isEmpty()) {
            throw new IllegalStateException("Network is not connected; unreachable stations: " + islands);
        }
        return graph;
    }

    public static MetroGraph loadFromClasspath() {
        ClassLoader cl = NetworkLoader.class.getClassLoader();
        try (InputStream s = cl.getResourceAsStream("data/stations.csv");
             InputStream c = cl.getResourceAsStream("data/connections.csv")) {
            if (s == null || c == null) {
                throw new IllegalStateException("data/stations.csv or data/connections.csv missing from classpath");
            }
            return load(s, c);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Station> readStations(InputStream in) {
        List<Station> out = new ArrayList<>();
        for (String[] row : rows(in, 4)) {
            Set<Line> lines = EnumSet.noneOf(Line.class);
            Arrays.stream(row[3].split("\\|")).map(String::trim).map(Line::valueOf).forEach(lines::add);
            out.add(new Station(row[0].trim(), row[1].trim(), row[2].trim(), lines));
        }
        if (out.isEmpty()) {
            throw new IllegalStateException("stations.csv is empty");
        }
        return out;
    }

    private static List<Connection> readConnections(InputStream in) {
        List<Connection> out = new ArrayList<>();
        for (String[] row : rows(in, 4)) {
            out.add(new Connection(row[0].trim(), row[1].trim(), Line.valueOf(row[2].trim()),
                    Double.parseDouble(row[3].trim())));
        }
        return out;
    }

    private static List<String[]> rows(InputStream in, int expectedCols) {
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String header = br.readLine();
            if (header == null) {
                return rows;
            }
            String line;
            int lineNo = 1;
            while ((line = br.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) {
                    continue;
                }
                String[] cols = line.split(",", -1);
                if (cols.length != expectedCols) {
                    throw new IllegalStateException("Line " + lineNo + ": expected " + expectedCols
                            + " columns but got " + cols.length + " -> " + line);
                }
                rows.add(cols);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows;
    }
}
