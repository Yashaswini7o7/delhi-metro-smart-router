package com.metro.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.metro.algo.RouteMode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripParserTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 27, 22, 0);
    private final RuleBasedTripParser rules = new RuleBasedTripParser();

    private TripIntent parse(String q) {
        return rules.parse(q, NOW).orElseThrow(() -> new AssertionError("not parsed: " + q));
    }

    @Test
    void fromToPattern() {
        TripIntent t = parse("from Saket to Kashmere Gate");
        assertEquals("Saket", t.fromText());
        assertEquals("Kashmere Gate", t.toText());
        assertEquals(RouteMode.FASTEST, t.mode());
    }

    @Test
    void conversationalRequestWithTimeAndCrowdPreference() {
        TripIntent t = parse("I'm at Hauz Khas, need to reach the airport by 9 avoiding crowds");
        assertEquals("Hauz Khas", t.fromText());
        assertEquals("airport", t.toText());
        assertEquals(RouteMode.LEAST_CROWDED, t.mode());
        // 9 o'clock has already passed at 22:00, so it means tomorrow morning
        assertEquals(LocalDateTime.of(2026, 11, 28, 9, 0), t.travelTime());
    }

    @Test
    void modeKeywordsAreNotPartOfStationName() {
        TripIntent t = parse("route Lajpat Nagar -> INA cheapest");
        assertEquals("INA", t.toText());
        assertEquals(RouteMode.SHORTEST, t.mode());
        assertEquals(RouteMode.FEWEST_INTERCHANGES,
                parse("Rajiv Chowk to Noida Sector 18 with fewest changes").mode());
    }

    @Test
    void tomorrowWithExplicitTime() {
        assertEquals(LocalDateTime.of(2026, 11, 28, 8, 30), parse("from dwarka to cp tomorrow at 8:30 am").travelTime());
    }

    @Test
    void textWithoutATripIsRejected() {
        assertTrue(rules.parse("hello there", NOW).isEmpty());
    }

    @Test
    void llmJsonIsConvertedAndValidated() throws Exception {
        LlmTripParser llm = new LlmTripParser("http://unused", "key", "model", List.of("Saket"), rules);
        ObjectMapper om = new ObjectMapper();

        TripIntent t = llm.toIntent(om.readTree(
                "{\"from\":\"Hauz Khas\",\"to\":\"IGI Airport\",\"mode\":\"LEAST_CROWDED\",\"time\":\"09:00\",\"day_offset\":0}"),
                NOW).orElseThrow();
        assertEquals("IGI Airport", t.toText());
        assertEquals(RouteMode.LEAST_CROWDED, t.mode());
        assertEquals(LocalDateTime.of(2026, 11, 28, 9, 0), t.travelTime());
        assertEquals("llm", t.parsedBy());

        assertTrue(llm.toIntent(om.readTree("{\"from\":null,\"to\":\"Saket\"}"), NOW).isEmpty());
        assertEquals(RouteMode.FASTEST, llm.toIntent(om.readTree(
                "{\"from\":\"A\",\"to\":\"B\",\"mode\":\"TELEPORT\"}"), NOW).orElseThrow().mode());
    }

    @Test
    void llmFailureFallsBackToRules() {
        // unreachable endpoint -> exception inside -> rule-based result
        LlmTripParser llm = new LlmTripParser("http://127.0.0.1:1", "key", "model", List.of(), rules);
        TripIntent t = llm.parse("from Saket to Rajiv Chowk", NOW).orElseThrow();
        assertEquals("rules", t.parsedBy());
    }
}
