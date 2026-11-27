package com.metro.ai;

import com.metro.data.NetworkLoader;
import com.metro.domain.Station;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StationMatcherTest {

    private final StationMatcher matcher = new StationMatcher(NetworkLoader.loadFromClasspath());

    private String match(String q) {
        return matcher.match(q).station().map(Station::name).orElse(null);
    }

    @Test
    void exactAndNoisyNames() {
        assertEquals("Rajiv Chowk", match("Rajiv Chowk"));
        assertEquals("Rajiv Chowk", match("rajiv chowk metro station"));
    }

    @Test
    void aliases() {
        assertEquals("Rajiv Chowk", match("CP"));
        assertEquals("IGI Airport", match("airport"));
        assertEquals("Dilli Haat INA", match("INA"));
    }

    @Test
    void typosAreFixed() {
        assertEquals("Hauz Khas", match("hauz khaas"));
        assertEquals("Kashmere Gate", match("kashmiri gate"));
    }

    @Test
    void ambiguousQueryReturnsSuggestionsInsteadOfGuessing() {
        StationMatcher.MatchResult r = matcher.match("Noida");
        assertTrue(r.station().isEmpty());
        assertFalse(r.suggestions().isEmpty());
    }

    @Test
    void levenshteinBasics() {
        assertEquals(0, StationMatcher.levenshtein("saket", "saket"));
        assertEquals(1, StationMatcher.levenshtein("saket", "sakit"));
        assertEquals(3, StationMatcher.levenshtein("kitten", "sitting"));
    }
}
