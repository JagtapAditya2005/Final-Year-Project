package com.attendance.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HaversineDistanceCalculatorTest {

    // Pune College Campus Reference: 18.520430, 73.856744
    private static final double CAMPUS_LAT = 18.520430;
    private static final double CAMPUS_LON = 73.856744;

    @Test
    @DisplayName("Same point should return 0 distance")
    void testSameCoordinatesReturnZeroDistance() {
        double distance = HaversineDistanceCalculator.calculateDistanceMeters(
                CAMPUS_LAT, CAMPUS_LON, CAMPUS_LAT, CAMPUS_LON
        );
        assertEquals(0.0, distance, 0.001);
    }

    @Test
    @DisplayName("Nearby point within 100m should be within 200m geofence")
    void testNearbyPointInsideGeofence() {
        // ~70 meters north
        double nearbyLat = CAMPUS_LAT + 0.00063;
        double nearbyLon = CAMPUS_LON;

        double distance = HaversineDistanceCalculator.calculateDistanceMeters(
                CAMPUS_LAT, CAMPUS_LON, nearbyLat, nearbyLon
        );

        assertTrue(distance < 100.0, "Distance should be under 100m");
        assertTrue(HaversineDistanceCalculator.isWithinGeofence(CAMPUS_LAT, CAMPUS_LON, nearbyLat, nearbyLon, 200.0));
    }

    @Test
    @DisplayName("Point 5km away should be outside permitted radius")
    void testFarPointOutsideGeofence() {
        // 5 km away
        double farLat = CAMPUS_LAT + 0.045;
        double farLon = CAMPUS_LON + 0.045;

        double distance = HaversineDistanceCalculator.calculateDistanceMeters(
                CAMPUS_LAT, CAMPUS_LON, farLat, farLon
        );

        assertTrue(distance > 3000.0, "Distance should be several kilometers");
        assertFalse(HaversineDistanceCalculator.isWithinGeofence(CAMPUS_LAT, CAMPUS_LON, farLat, farLon, 200.0));
    }

    @Test
    @DisplayName("Invalid coordinates should throw IllegalArgumentException")
    void testInvalidCoordinatesValidation() {
        assertThrows(IllegalArgumentException.class, () ->
                HaversineDistanceCalculator.validateCoordinates(95.0, 10.0));

        assertThrows(IllegalArgumentException.class, () ->
                HaversineDistanceCalculator.validateCoordinates(-91.0, 10.0));

        assertThrows(IllegalArgumentException.class, () ->
                HaversineDistanceCalculator.validateCoordinates(10.0, 185.0));

        assertThrows(IllegalArgumentException.class, () ->
                HaversineDistanceCalculator.validateCoordinates(10.0, -190.0));

        assertThrows(IllegalArgumentException.class, () ->
                HaversineDistanceCalculator.validateCoordinates(Double.NaN, 10.0));

        assertThrows(IllegalArgumentException.class, () ->
                HaversineDistanceCalculator.validateCoordinates(Double.POSITIVE_INFINITY, 10.0));

        assertThrows(IllegalArgumentException.class, () ->
                HaversineDistanceCalculator.validateCoordinates(10.0, Double.NEGATIVE_INFINITY));
    }

    @Test
    @DisplayName("Known reference distance (Pune to Mumbai) and International Date Line crossing")
    void testReferenceDistanceAndDateLineCrossing() {
        // Pune (18.520430, 73.856744) to Mumbai (19.076090, 72.877426) ~ 120.1 km
        double puneToMumbai = HaversineDistanceCalculator.calculateDistanceMeters(
                18.520430, 73.856744, 19.076090, 72.877426
        );
        assertEquals(120100.0, puneToMumbai, 1500.0);

        // International Date Line: 0.0, 179.999 to 0.0, -179.999 (~222.4m, not 40,000km)
        double dateLineDist = HaversineDistanceCalculator.calculateDistanceMeters(
                0.0, 179.999, 0.0, -179.999
        );
        assertEquals(222.39, dateLineDist, 5.0);
    }
}
