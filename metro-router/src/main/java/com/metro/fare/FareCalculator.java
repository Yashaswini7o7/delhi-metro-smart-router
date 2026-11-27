package com.metro.fare;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Delhi Metro fare by distance slab (revision effective 25 Aug 2025).
 *
 * The original course project charged a flat per-km rate; DMRC actually uses
 * distance SLABS, with cheaper slabs on Sundays and national holidays.
 * Fare is charged on the SHORTEST distance between the two stations,
 * no matter which route you actually ride - so callers should pass the
 * distance of the SHORTEST-mode route, not the fastest one.
 *
 * Verify the slabs against the official DMRC site before relying on them;
 * fares change. Airport Express Line has its own fare table (not modelled).
 */
public final class FareCalculator {

    private record Slab(double upToKm, int normalFare, int holidayFare, String label) {
    }

    private static final List<Slab> SLABS = List.of(
            new Slab(2, 11, 11, "0-2 km"),
            new Slab(5, 21, 11, "2-5 km"),
            new Slab(12, 32, 21, "5-12 km"),
            new Slab(21, 43, 32, "12-21 km"),
            new Slab(32, 54, 43, "21-32 km"),
            new Slab(Double.MAX_VALUE, 64, 54, "32+ km"));

    private static final Set<MonthDay> NATIONAL_HOLIDAYS = Set.of(
            MonthDay.of(1, 26), MonthDay.of(8, 15), MonthDay.of(10, 2));

    public record FareQuote(int fareInr, String slab, boolean discountedDay, List<String> notes) {
    }

    public FareQuote quote(double shortestDistanceKm, LocalDate travelDate, boolean usesAirportExpress) {
        if (shortestDistanceKm <= 0) {
            throw new IllegalArgumentException("Distance must be positive");
        }
        boolean holiday = isDiscountDay(travelDate);
        Slab slab = SLABS.stream().filter(s -> shortestDistanceKm <= s.upToKm()).findFirst().orElseThrow();
        List<String> notes = new ArrayList<>();
        if (holiday) {
            notes.add("Sunday/national-holiday fare applied");
        }
        if (usesAirportExpress) {
            notes.add("Airport Express Line has a separate, higher fare table - this is an estimate");
        }
        return new FareQuote(holiday ? slab.holidayFare() : slab.normalFare(), slab.label(), holiday, notes);
    }

    static boolean isDiscountDay(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SUNDAY || NATIONAL_HOLIDAYS.contains(MonthDay.from(date));
    }
}
