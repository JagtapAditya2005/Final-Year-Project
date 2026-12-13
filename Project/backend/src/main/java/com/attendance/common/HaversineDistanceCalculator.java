package com.attendance.common;

public class HaversineDistanceCalculator {

    public static final double EARTH_RADIUS_METERS = 6371000.0; // Mean WGS84/IUGG Earth radius in metres
    public static final double MAX_PLAUSIBLE_ACCURACY_METERS = 50000.0; // Upper physical threshold before coarse GeoIP fallback

    public enum GeofenceDecision {
        DEFINITELY_INSIDE,
        UNCERTAIN,
        DEFINITELY_OUTSIDE
    }

    public record GeofenceEvaluation(
            double distanceMeters,
            double accuracyMeters,
            double radiusMeters,
            double nearestPossibleDistanceMeters,
            double farthestPossibleDistanceMeters,
            GeofenceDecision decision,
            String qualityCategory
    ) {}

    /**
     * Calculates the great-circle distance between two geographic coordinates in metres
     * using the Haversine formula with full IEEE-754 intermediate precision.
     */
    public static double calculateDistanceMeters(double lat1, double lon1, double lat2, double lon2) {
        validateCoordinates(lat1, lon1);
        validateCoordinates(lat2, lon2);

        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double deltaPhi = Math.toRadians(lat2 - lat1);
        double deltaLambda = Math.toRadians(lon2 - lon1);

        double sinHalfDeltaPhi = Math.sin(deltaPhi / 2.0);
        double sinHalfDeltaLambda = Math.sin(deltaLambda / 2.0);

        double a = sinHalfDeltaPhi * sinHalfDeltaPhi +
                   Math.cos(phi1) * Math.cos(phi2) *
                   sinHalfDeltaLambda * sinHalfDeltaLambda;

        // Clamp intermediate value into [0, 1] to guard against floating-point inaccuracies
        a = Math.min(1.0, Math.max(0.0, a));

        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));

        return EARTH_RADIUS_METERS * c;
    }

    /**
     * Accuracy-aware geofence evaluation incorporating horizontal uncertainty radius A.
     * - DEFINITELY_INSIDE: D + A <= R
     * - DEFINITELY_OUTSIDE: D - A > R
     * - UNCERTAIN: D - A <= R < D + A (uncertainty circle straddles geofence boundary)
     */
    public static GeofenceEvaluation evaluateGeofence(
            double centerLat,
            double centerLon,
            double clientLat,
            double clientLon,
            double accuracyMeters,
            double permittedRadiusMeters) {
        if (!Double.isFinite(permittedRadiusMeters) || permittedRadiusMeters <= 0.0) {
            throw new IllegalArgumentException("Permitted radius must be positive finite metres: " + permittedRadiusMeters);
        }
        validateAccuracyFinitePositive(accuracyMeters);

        double distance = calculateDistanceMeters(centerLat, centerLon, clientLat, clientLon);
        double nearestPossible = Math.max(0.0, distance - accuracyMeters);
        double farthestPossible = distance + accuracyMeters;

        GeofenceDecision decision;
        if (farthestPossible <= permittedRadiusMeters) {
            decision = GeofenceDecision.DEFINITELY_INSIDE;
        } else if (nearestPossible > permittedRadiusMeters) {
            decision = GeofenceDecision.DEFINITELY_OUTSIDE;
        } else {
            decision = GeofenceDecision.UNCERTAIN;
        }

        return new GeofenceEvaluation(
                distance,
                accuracyMeters,
                permittedRadiusMeters,
                nearestPossible,
                farthestPossible,
                decision,
                classifyAccuracyQuality(accuracyMeters)
        );
    }

    /**
     * Point-in-circle check when only coordinates + radius are evaluated.
     */
    public static boolean isWithinGeofence(double centerLat, double centerLon,
                                          double clientLat, double clientLon,
                                          double permittedRadiusMeters) {
        double distance = calculateDistanceMeters(centerLat, centerLon, clientLat, clientLon);
        return distance <= permittedRadiusMeters;
    }

    public static void validateCoordinates(double lat, double lon) {
        if (!Double.isFinite(lat) || !Double.isFinite(lon)) {
            throw new IllegalArgumentException("Coordinates must be finite numbers (not NaN or Infinity)");
        }
        if (lat < -90.0 || lat > 90.0) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90 degrees: " + lat);
        }
        if (lon < -180.0 || lon > 180.0) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180 degrees: " + lon);
        }
    }

    public static void validateAccuracyFinitePositive(double accuracyMeters) {
        if (!Double.isFinite(accuracyMeters)) {
            throw new IllegalArgumentException("GPS accuracy must be finite (not NaN or Infinity)");
        }
        if (accuracyMeters <= 0.0) {
            throw new IllegalArgumentException("GPS accuracy must be strictly greater than 0 metres: " + accuracyMeters);
        }
    }

    public static String classifyAccuracyQuality(double accuracyMeters) {
        if (!Double.isFinite(accuracyMeters) || accuracyMeters <= 0.0) {
            return "INVALID";
        }
        if (accuracyMeters <= 15.0) return "EXCELLENT";
        if (accuracyMeters <= 30.0) return "GOOD";
        if (accuracyMeters <= 50.0) return "MODERATE";
        return "POOR";
    }
}
