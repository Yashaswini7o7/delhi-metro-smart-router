package com.metro.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.metro.algo.RouteMode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Uses an LLM to turn free text into a TripIntent (structured extraction).
 *
 * Works with any OpenAI-compatible Chat Completions endpoint (OpenAI, Groq,
 * Google Gemini's OpenAI-compatible endpoint, local Ollama, ...), configured by
 * base URL + model + API key.
 *
 * Design choices worth explaining in an interview:
 *  - The LLM ONLY extracts fields. Routing, fares and crowd numbers come from our
 *    own deterministic code, so the model can't hallucinate a route or a fare.
 *  - JSON mode + temperature 0 -> parseable, repeatable output.
 *  - Station list in the prompt lets the model map "CP" or "the airport" to real names.
 *  - Any failure (no key, timeout, bad JSON) falls back to the rule-based parser.
 */
public final class LlmTripParser implements TripIntentParser {

    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final String stationList;
    private final TripIntentParser fallback;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();

    public LlmTripParser(String baseUrl, String apiKey, String model, Collection<String> stationNames,
                         TripIntentParser fallback) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.stationList = String.join(", ", stationNames);
        this.fallback = fallback;
    }

    @Override
    public Optional<TripIntent> parse(String text, LocalDateTime now) {
        try {
            String content = callLlm(text, now);
            return toIntent(json.readTree(content), now).or(() -> fallback.parse(text, now));
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return fallback.parse(text, now);
        }
    }

    String systemPrompt(LocalDateTime now) {
        return """
                You extract Delhi Metro trip requests into JSON. Reply with ONLY a JSON object:
                {"from": string|null, "to": string|null,
                 "mode": "FASTEST"|"SHORTEST"|"FEWEST_INTERCHANGES"|"LEAST_CROWDED",
                 "time": "HH:MM" (24h) or null, "day_offset": 0 or 1}
                Rules:
                - "from" and "to" must be copied EXACTLY from this station list when possible: %s
                - Map landmarks to their station (e.g. Connaught Place/CP -> Rajiv Chowk, the airport -> IGI Airport).
                - mode: crowds/rush/seat -> LEAST_CROWDED; fewer changes -> FEWEST_INTERCHANGES;
                  cheapest/shortest -> SHORTEST; otherwise FASTEST.
                - day_offset is 1 only if the user says tomorrow.
                - If source or destination is missing, set it to null. Never invent stations.
                Current local time: %s
                """.formatted(stationList, now.toLocalTime().withNano(0));
    }

    private String callLlm(String text, LocalDateTime now) throws Exception {
        Map<String, Object> body = Map.of(
                "model", model,
                "temperature", 0,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt(now)),
                        Map.of("role", "user", "content", text)));
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("LLM returned HTTP " + resp.statusCode());
        }
        return json.readTree(resp.body()).path("choices").path(0).path("message").path("content").asText();
    }

    Optional<TripIntent> toIntent(JsonNode n, LocalDateTime now) {
        String from = n.path("from").isTextual() ? n.path("from").asText().trim() : "";
        String to = n.path("to").isTextual() ? n.path("to").asText().trim() : "";
        if (from.isEmpty() || to.isEmpty()) {
            return Optional.empty();
        }
        RouteMode mode;
        try {
            mode = RouteMode.valueOf(n.path("mode").asText("FASTEST"));
        } catch (IllegalArgumentException e) {
            mode = RouteMode.FASTEST;
        }
        boolean tomorrow = n.path("day_offset").asInt(0) == 1;
        LocalDateTime when = now.plusDays(tomorrow ? 1 : 0);
        if (n.path("time").isTextual()) {
            try {
                when = when.with(LocalTime.parse(n.path("time").asText()));
                if (!tomorrow && when.isBefore(now)) {
                    when = when.plusDays(1); // a time that already passed today means tomorrow
                }
            } catch (Exception ignored) {
                // keep "now" if the model returned an odd time format
            }
        }
        return Optional.of(new TripIntent(from, to, mode, when, "llm"));
    }
}
