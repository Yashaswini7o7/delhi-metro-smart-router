package com.metro.service;

import java.util.List;

public class StationNotFoundException extends RuntimeException {

    private final List<String> suggestions;

    public StationNotFoundException(String query, List<String> suggestions) {
        super("No station matches '" + query + "'");
        this.suggestions = List.copyOf(suggestions);
    }

    public List<String> suggestions() {
        return suggestions;
    }
}
