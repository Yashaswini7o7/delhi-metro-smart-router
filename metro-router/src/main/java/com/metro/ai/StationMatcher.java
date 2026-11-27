package com.metro.ai;

import com.metro.domain.MetroGraph;
import com.metro.domain.Station;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Turns messy user text ("rajiv chowk metro", "CP", "hauz khaas") into a Station.
 *
 * Matching cascade, cheapest and most reliable first:
 *   1. exact match on normalised name or id
 *   2. known aliases (CP -> Rajiv Chowk)
 *   3. unique substring match
 *   4. fuzzy match with Levenshtein edit distance (handles typos)
 * If nothing is close enough we return suggestions instead of guessing.
 */
public final class StationMatcher {

    public record MatchResult(Optional<Station> station, List<String> suggestions) {
    }

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("cp", "RAJIV_CHOWK"),
            Map.entry("connaught place", "RAJIV_CHOWK"),
            Map.entry("airport", "IGI_AIRPORT"),
            Map.entry("t3", "IGI_AIRPORT"),
            Map.entry("terminal 3", "IGI_AIRPORT"),
            Map.entry("t1", "TERMINAL_1_IGI_AIRPORT"),
            Map.entry("ina", "DILLI_HAAT_INA"),
            Map.entry("dilli haat", "DILLI_HAAT_INA"),
            Map.entry("nizamuddin", "SARAI_KALE_KHAN_NIZAMUDDIN"),
            Map.entry("north campus", "VISHWAVIDYALAYA"),
            Map.entry("du north campus", "VISHWAVIDYALAYA"),
            Map.entry("south campus", "DURGABAI_DESHMUKH_SOUTH_CAMPUS"),
            Map.entry("cyber city", "SIKANDERPUR"),
            Map.entry("red fort", "LAL_QILA"),
            Map.entry("new delhi railway station", "NEW_DELHI"),
            Map.entry("ndls", "NEW_DELHI"),
            Map.entry("isbt", "KASHMERE_GATE"),
            Map.entry("gurgaon", "MILLENNIUM_CITY_CENTRE_GURUGRAM"));

    private final MetroGraph graph;
    private final Map<String, Station> byNormalisedName = new HashMap<>();

    public StationMatcher(MetroGraph graph) {
        this.graph = graph;
        for (Station s : graph.stations()) {
            byNormalisedName.put(normalise(s.name()), s);
            byNormalisedName.put(normalise(s.id().replace('_', ' ')), s);
        }
    }

    public MatchResult match(String raw) {
        if (raw == null || raw.isBlank()) {
            return new MatchResult(Optional.empty(), List.of());
        }
        String q = normalise(raw);

        Station exact = byNormalisedName.get(q);
        if (exact != null) {
            return found(exact);
        }
        String aliasId = ALIASES.get(q);
        if (aliasId != null) {
            return graph.station(aliasId).map(StationMatcher::found).orElseGet(() -> notFound(List.of()));
        }

        List<Station> containing = graph.stations().stream()
                .filter(s -> {
                    String n = normalise(s.name());
                    return q.length() >= 3 && (n.contains(q) || q.contains(n));
                })
                .toList();
        if (containing.size() == 1) {
            return found(containing.get(0));
        }

        record Scored(Station s, double score) {
        }
        List<Scored> scored = new ArrayList<>();
        for (Station s : graph.stations()) {
            String n = normalise(s.name());
            double sim = 1.0 - (double) levenshtein(q, n) / Math.max(q.length(), n.length());
            scored.add(new Scored(s, sim));
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        List<String> suggestions = scored.stream().limit(3).map(x -> x.s().name()).toList();

        Scored top = scored.get(0);
        boolean clearWinner = scored.size() < 2 || top.score() - scored.get(1).score() > 0.05;
        if (top.score() >= 0.75 && clearWinner) {
            return found(top.s());
        }
        if (!containing.isEmpty()) {
            suggestions = containing.stream().map(Station::name).limit(5).toList();
        }
        return notFound(suggestions);
    }

    private static MatchResult found(Station s) {
        return new MatchResult(Optional.of(s), List.of());
    }

    private static MatchResult notFound(List<String> suggestions) {
        return new MatchResult(Optional.empty(), suggestions);
    }

    static String normalise(String s) {
        String out = s.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\b(metro|station|stn)\\b", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return out;
    }

    /** Classic O(n*m) dynamic-programming edit distance, using two rolling rows. */
    static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int sub = prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                cur[j] = Math.min(sub, Math.min(prev[j] + 1, cur[j - 1] + 1));
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return prev[b.length()];
    }
}
