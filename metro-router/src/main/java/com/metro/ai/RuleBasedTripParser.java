package com.metro.ai;

import com.metro.algo.RouteMode;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regex-based parser. Two jobs:
 *   1. Works with no API key, so the project runs for anyone who clones it.
 *   2. It's the BASELINE for evaluating the LLM parser (see /eval in the README).
 */
public final class RuleBasedTripParser implements TripIntentParser {

    // words that end a station phrase: "to Rajiv Chowk BY 9", "to Saket AVOIDING crowds"
    private static final String STOP = "(?=\\s+(?:by|at|before|around|avoiding|avoid|with|via|using|on|tomorrow|today|tonight|in the|fastest|quickest|shortest|cheapest|cheap|least|fewest|minimum|fast|quickly|asap|please|now)\\b|[,.?!]|$)";

    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("from\\s+(.+?)\\s+to\\s+(.+?)" + STOP, Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?:i'?m at|i am at|at|starting at|start at)\\s+(.+?)\\s*[,.]?\\s*(?:and\\s+)?(?:need to|want to|have to|going to|gotta)?\\s*(?:reach|go to|get to|head to|travel to)\\s+(.+?)" + STOP, Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(?:route\\s+)?(.+?)\\s+(?:to|->|→)\\s+(.+?)" + STOP, Pattern.CASE_INSENSITIVE));

    private static final Pattern TIME = Pattern.compile(
            "\\b(?:at|by|around|before)\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b", Pattern.CASE_INSENSITIVE);

    @Override
    public Optional<TripIntent> parse(String text, LocalDateTime now) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String t = text.trim();
        for (Pattern p : PATTERNS) {
            Matcher m = p.matcher(t);
            if (m.find()) {
                String from = clean(m.group(1));
                String to = clean(m.group(2));
                if (!from.isEmpty() && !to.isEmpty()) {
                    return Optional.of(new TripIntent(from, to, detectMode(t), detectTime(t, now), "rules"));
                }
            }
        }
        return Optional.empty();
    }

    static RouteMode detectMode(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        if (t.matches(".*\\b(crowd|crowded|crowds|rush|packed|empty|less busy|not busy|seat)\\b.*")) {
            return RouteMode.LEAST_CROWDED;
        }
        if (t.matches(".*\\b(fewest|least|minimum|no|less|without)\\s+(changes?|interchanges?|transfers?|switch(es)?)\\b.*")
                || t.contains("direct")) {
            return RouteMode.FEWEST_INTERCHANGES;
        }
        if (t.matches(".*\\b(shortest|cheapest|cheap|distance)\\b.*")) {
            return RouteMode.SHORTEST;
        }
        return RouteMode.FASTEST;
    }

    static LocalDateTime detectTime(String text, LocalDateTime now) {
        LocalDateTime base = now;
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("tomorrow")) {
            base = base.plusDays(1);
        }
        Matcher m = TIME.matcher(text);
        if (!m.find()) {
            return base;
        }
        int hour = Integer.parseInt(m.group(1));
        int minute = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        String ampm = m.group(3) == null ? null : m.group(3).toLowerCase(Locale.ROOT);
        if (hour > 23 || minute > 59) {
            return base;
        }
        if ("pm".equals(ampm) && hour < 12) {
            hour += 12;
        } else if ("am".equals(ampm) && hour == 12) {
            hour = 0;
        } else if (ampm == null && hour >= 1 && hour <= 6) {
            hour += 12; // "at 5" in a metro context almost always means 5 pm
        }
        LocalDateTime when = base.with(LocalTime.of(hour, minute));
        if (when.isBefore(now) && !lower.contains("today")) {
            when = when.plusDays(1); // "by 9" asked at 10 pm means tomorrow morning
        }
        return when;
    }

    private static String clean(String s) {
        return s.replaceAll("(?i)^(the)\\s+", "")
                .replaceAll("(?i)\\s+(metro|station|metro station)$", "")
                .replaceAll("[\"']", "")
                .trim();
    }
}
