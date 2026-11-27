package com.metro.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * API request/response shapes. Kept separate from domain objects so the
 * public API can stay stable even if internal classes change.
 */
public final class Dtos {

    private Dtos() {
    }

    public record StationDto(String id, String name, String category, List<String> lines, boolean interchange) {
    }

    public record LegDto(String line, String from, String to, int stops, List<String> stations,
                        double distanceKm, double minutes) {
    }

    public record RouteResponse(String from, String to, String mode,
                                double distanceKm, double estimatedMinutes, int interchanges,
                                int fareInr, String fareSlab, List<String> fareNotes,
                                Double avgCrowdLevel, String crowdLabel, String crowdSource,
                                String summary, List<String> steps, List<LegDto> legs) {
    }

    public record AskRequest(@NotBlank @Size(max = 500) String query) {
    }

    public record Interpretation(String from, String to, String mode, String travelTime, String parsedBy) {
    }

    public record AskResponse(String query, Interpretation understood, String answer, RouteResponse route) {
    }

    public record ErrorResponse(String error, String message, List<String> suggestions) {
    }
}
