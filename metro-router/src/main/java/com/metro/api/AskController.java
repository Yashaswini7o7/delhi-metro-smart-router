package com.metro.api;

import com.metro.ai.TripIntent;
import com.metro.ai.TripIntentParser;
import com.metro.api.dto.Dtos.AskRequest;
import com.metro.api.dto.Dtos.AskResponse;
import com.metro.api.dto.Dtos.Interpretation;
import com.metro.api.dto.Dtos.RouteResponse;
import com.metro.service.RoutePlanner;
import com.metro.service.RoutePlanner.Plan;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * POST /api/v1/ask  {"query": "I'm at Hauz Khas, need to reach the airport by 9 avoiding crowds"}
 *
 * Pipeline: free text -> (LLM or rules) structured intent -> deterministic routing -> template answer.
 */
@RestController
@RequestMapping("/api/v1")
public class AskController {

    private final TripIntentParser parser;
    private final RoutePlanner planner;
    private final RouteMapper mapper;
    private final Clock clock;

    public AskController(TripIntentParser parser, RoutePlanner planner, RouteMapper mapper, Clock clock) {
        this.parser = parser;
        this.planner = planner;
        this.mapper = mapper;
        this.clock = clock;
    }

    @PostMapping("/ask")
    public AskResponse ask(@Valid @RequestBody AskRequest req) {
        LocalDateTime now = LocalDateTime.now(clock).withSecond(0).withNano(0);
        Optional<TripIntent> parsed = parser.parse(req.query(), now);
        if (parsed.isEmpty()) {
            throw new IllegalArgumentException(
                    "Couldn't find a start and destination. Try: 'from Saket to Kashmere Gate'.");
        }
        TripIntent intent = parsed.get();
        Plan plan = planner.plan(intent.fromText(), intent.toText(), intent.mode(), intent.travelTime());
        RouteResponse route = mapper.toResponse(plan);

        String answer = route.summary() + " " + String.join(". ", route.steps()) + ".";
        Interpretation understood = new Interpretation(plan.from().name(), plan.to().name(),
                intent.mode().name(), intent.travelTime().toString(), intent.parsedBy());
        return new AskResponse(req.query(), understood, answer, route);
    }
}
