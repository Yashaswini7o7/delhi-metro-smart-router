package com.metro.fare;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FareCalculatorTest {

    private final FareCalculator calc = new FareCalculator();
    private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 1);
    private static final LocalDate SUNDAY = LocalDate.of(2026, 11, 29);

    @Test
    void weekdaySlabs() {
        assertEquals(11, calc.quote(1.5, TUESDAY, false).fareInr());
        assertEquals(21, calc.quote(4.0, TUESDAY, false).fareInr());
        assertEquals(32, calc.quote(10.2, TUESDAY, false).fareInr());
        assertEquals(43, calc.quote(18.7, TUESDAY, false).fareInr());
        assertEquals(54, calc.quote(30.0, TUESDAY, false).fareInr());
        assertEquals(64, calc.quote(45.0, TUESDAY, false).fareInr());
    }

    @Test
    void slabBoundaryBelongsToLowerSlab() {
        assertEquals(21, calc.quote(5.0, TUESDAY, false).fareInr());
        assertEquals(32, calc.quote(5.01, TUESDAY, false).fareInr());
    }

    @Test
    void sundayAndNationalHolidaysAreCheaper() {
        assertEquals(32, calc.quote(15.0, SUNDAY, false).fareInr());
        assertTrue(calc.quote(15.0, SUNDAY, false).discountedDay());
        assertTrue(FareCalculator.isDiscountDay(LocalDate.of(2027, 1, 26)));
        assertFalse(FareCalculator.isDiscountDay(TUESDAY));
    }

    @Test
    void airportExpressAddsANote() {
        assertFalse(calc.quote(20, TUESDAY, true).notes().isEmpty());
    }
}
