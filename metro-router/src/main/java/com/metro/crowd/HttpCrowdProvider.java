package com.metro.crowd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Calls the Python crowd-forecasting service (POST /predict).
 *
 * Production-style concerns handled here (good interview talking points):
 *  - Timeout: a slow ML service must not make routing slow.
 *  - Fallback: on any failure, use the heuristic provider instead of erroring.
 *  - Caching: forecasts are per hour, so we cache by (hour bucket) and avoid
 *    calling the model again for every request in the same hour.
 */
public final class HttpCrowdProvider implements CrowdProvider {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final String baseUrl;
    private final CrowdProvider fallback;
    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();
    private final Map<LocalDateTime, Map<String, Double>> cache = new ConcurrentHashMap<>();

    public HttpCrowdProvider(String baseUrl, CrowdProvider fallback, Duration timeout) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.fallback = fallback;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public CrowdForecast forecast(Collection<String> stationIds, LocalDateTime at) {
        LocalDateTime hour = at.truncatedTo(ChronoUnit.HOURS);
        Map<String, Double> cached = cache.get(hour);
        if (cached != null && cached.keySet().containsAll(stationIds)) {
            return new CrowdForecast(cached, "ml-forecast (cached)");
        }
        try {
            String body = json.writeValueAsString(Map.of(
                    "station_ids", List.copyOf(stationIds),
                    "timestamp", hour.format(ISO)));
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/predict"))
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                throw new IllegalStateException("crowd service returned " + resp.statusCode());
            }
            Map<String, Double> levels = new HashMap<>();
            JsonNode predictions = json.readTree(resp.body()).path("predictions");
            for (JsonNode p : predictions) {
                levels.put(p.path("station_id").asText(), p.path("crowd_level").asDouble());
            }
            if (cache.size() > 48) {
                cache.clear(); // simple bound on memory; an LRU would be the next step
            }
            cache.put(hour, levels);
            return new CrowdForecast(levels, "ml-forecast");
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new CrowdForecast(fallback.forecast(stationIds, at).levels(),
                    "heuristic (ml service unavailable)");
        }
    }
}
