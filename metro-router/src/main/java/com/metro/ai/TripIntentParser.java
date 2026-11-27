package com.metro.ai;

import java.time.LocalDateTime;
import java.util.Optional;

public interface TripIntentParser {

    /**
     * @param now reference time, so "at 9" and "tomorrow" resolve deterministically (and testably)
     * @return empty if the text doesn't contain a recognisable source and destination
     */
    Optional<TripIntent> parse(String text, LocalDateTime now);
}
