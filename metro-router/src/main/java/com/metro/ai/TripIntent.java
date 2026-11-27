package com.metro.ai;

import com.metro.algo.RouteMode;

import java.time.LocalDateTime;

/**
 * Structured version of a free-text trip request.
 * "I'm at Hauz Khas, need to reach the airport by 9 avoiding crowds"
 *   -> from="Hauz Khas", to="airport", mode=LEAST_CROWDED, travelTime=today 09:00
 *
 * @param parsedBy "llm" or "rules" - useful for evaluating how often the LLM path is used
 */
public record TripIntent(String fromText, String toText, RouteMode mode, LocalDateTime travelTime, String parsedBy) {
}
