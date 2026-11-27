package com.metro.config;

import com.metro.ai.LlmTripParser;
import com.metro.ai.RuleBasedTripParser;
import com.metro.ai.StationMatcher;
import com.metro.ai.TripIntentParser;
import com.metro.algo.RouteFinder;
import com.metro.algo.TravelTimeModel;
import com.metro.crowd.CrowdProvider;
import com.metro.crowd.HeuristicCrowdProvider;
import com.metro.crowd.HttpCrowdProvider;
import com.metro.data.NetworkLoader;
import com.metro.domain.MetroGraph;
import com.metro.domain.Station;
import com.metro.fare.FareCalculator;
import com.metro.service.RoutePlanner;
import com.metro.service.TripDescriber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

/**
 * Wires the plain-Java core into Spring. All tunables come from application.yml
 * (and can be overridden with environment variables, e.g. CROWD_SERVICE_URL).
 */
@Configuration
public class MetroConfig {

    private static final Logger log = LoggerFactory.getLogger(MetroConfig.class);

    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Bean
    public MetroGraph metroGraph() {
        MetroGraph g = NetworkLoader.loadFromClasspath();
        log.info("Loaded metro network: {} stations, {} track segments", g.stationCount(), g.edgeCount());
        return g;
    }

    @Bean
    public RouteFinder routeFinder(MetroGraph graph,
                                   @Value("${metro.dwell-minutes:0.5}") double dwell,
                                   @Value("${metro.interchange-penalty-minutes:5}") double penalty,
                                   @Value("${metro.crowd-weight:1.5}") double crowdWeight) {
        return new RouteFinder(graph, new TravelTimeModel(dwell, penalty), crowdWeight);
    }

    @Bean
    public CrowdProvider crowdProvider(MetroGraph graph,
                                       @Value("${crowd.service-url:}") String url) {
        HeuristicCrowdProvider heuristic = new HeuristicCrowdProvider(graph);
        if (url == null || url.isBlank()) {
            log.info("crowd.service-url not set - using heuristic crowd levels");
            return heuristic;
        }
        log.info("Using ML crowd service at {}", url);
        return new HttpCrowdProvider(url, heuristic, Duration.ofSeconds(2));
    }

    @Bean
    public StationMatcher stationMatcher(MetroGraph graph) {
        return new StationMatcher(graph);
    }

    @Bean
    public RoutePlanner routePlanner(MetroGraph graph, RouteFinder finder, CrowdProvider crowd,
                                     StationMatcher matcher) {
        return new RoutePlanner(graph, finder, new FareCalculator(), crowd, matcher);
    }

    @Bean
    public TripDescriber tripDescriber(MetroGraph graph) {
        return new TripDescriber(graph);
    }

    @Bean
    public TripIntentParser tripIntentParser(MetroGraph graph,
                                             @Value("${llm.base-url:https://api.openai.com/v1}") String baseUrl,
                                             @Value("${llm.api-key:}") String apiKey,
                                             @Value("${llm.model:gpt-4o-mini}") String model) {
        RuleBasedTripParser rules = new RuleBasedTripParser();
        if (apiKey == null || apiKey.isBlank()) {
            log.info("LLM_API_KEY not set - /ask uses the rule-based parser");
            return rules;
        }
        log.info("/ask uses LLM model {} at {}", model, baseUrl);
        return new LlmTripParser(baseUrl, apiKey, model,
                graph.stations().stream().map(Station::name).sorted().toList(), rules);
    }
}
