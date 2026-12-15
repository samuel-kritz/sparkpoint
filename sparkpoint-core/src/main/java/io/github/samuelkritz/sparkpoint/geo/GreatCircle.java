package io.github.samuelkritz.sparkpoint.geo;

import java.util.Objects;

/**
 * Distances over the Earth's surface, treating the Earth as a sphere.
 *
 * <p>The spherical model is within about 0.5% of the true (ellipsoidal) distance, which is well
 * inside the accuracy of the inputs: satellite fire detections are located to a few hundred metres
 * at best, and rule thresholds are whole kilometres.
 *
 * <p>A route between two places is modelled as the great-circle segment joining them, the shortest
 * path over the surface. It is not the road a truck would actually drive.
 */
public final class GreatCircle {

    /** Mean Earth radius (IUGG), in kilometres. */
    static final double EARTH_RADIUS_KM = 6371.0088;

    private GreatCircle() {}

    /**
     * Returns the shortest distance over the surface between two points, in kilometres.
     */
    public static double distanceKm(GeoPoint from, GeoPoint to) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return EARTH_RADIUS_KM * angularDistance(from, to);
    }

    /**
     * Returns the shortest distance, in kilometres, from a point to any part of the route that runs
     * from {@code segmentStart} to {@code segmentEnd}.
     *
     * <p>If the point lies beside the route, this is the perpendicular (cross-track) distance. If it
     * lies beyond either end, it is the distance to that end.
     *
     * <p>Intended for routes shorter than a quarter of the way around the Earth (about 10,000 km).
     */
    public static double distanceToSegmentKm(GeoPoint point, GeoPoint segmentStart, GeoPoint segmentEnd) {
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(segmentStart, "segmentStart");
        Objects.requireNonNull(segmentEnd, "segmentEnd");

        double startToPoint = angularDistance(segmentStart, point);
        double startToEnd = angularDistance(segmentStart, segmentEnd);
        if (startToPoint == 0.0 || startToEnd == 0.0) {
            // The point is at the start, or the route has no length: either way the start is the nearest place.
            return EARTH_RADIUS_KM * startToPoint;
        }

        // Angle at the start between the direction of the route and the direction of the point.
        double angleOffRoute = initialBearing(segmentStart, point) - initialBearing(segmentStart, segmentEnd);
        if (Math.cos(angleOffRoute) < 0.0) {
            // The point is behind the start, so the start is the nearest place on the route.
            return EARTH_RADIUS_KM * startToPoint;
        }

        // Cross-track: how far the point is from the full great circle the route lies on.
        double crossTrack = Math.asin(clampToUnit(Math.sin(startToPoint) * Math.sin(angleOffRoute)));
        // Along-track: how far along that circle, from the start, the point's nearest place is.
        double alongTrack = Math.acos(clampToUnit(Math.cos(startToPoint) / Math.cos(crossTrack)));
        if (alongTrack > startToEnd) {
            // The nearest place on the circle is past the end of the route.
            return distanceKm(point, segmentEnd);
        }
        return EARTH_RADIUS_KM * Math.abs(crossTrack);
    }

    /**
     * Returns the smallest box containing the whole route from {@code start} to {@code end}.
     *
     * <p>This is more than the box around the two ends: away from the equator, a great circle bends
     * towards the nearer pole, so an east-west route can reach past both ends. At 40 degrees north, a
     * route 850 km long reaches about 12 km further north halfway along than at either end.
     *
     * @throws IllegalArgumentException if the shortest path between the ends crosses the antimeridian
     *     (180 degrees longitude) or the ends are half way round the world from each other in longitude
     */
    public static BoundingBox boundsOf(GeoPoint start, GeoPoint end) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        double longitudeDifference = Math.abs(end.longitude() - start.longitude());
        if (longitudeDifference > 180.0) {
            throw new IllegalArgumentException("the shortest path from " + start + " to " + end
                    + " crosses the antimeridian (180 degrees longitude), which is not supported");
        }
        if (longitudeDifference == 180.0) {
            throw new IllegalArgumentException("the ends " + start + " and " + end
                    + " are half way round the world in longitude, so the path between them runs over a pole");
        }

        BoundingBox ends = BoundingBox.around(start).including(end);

        // In 3-D, the route lies on the plane through the Earth's centre with this normal.
        double[] a = unitVector(start);
        double[] b = unitVector(end);
        double[] normal = cross(a, b);
        double normalLength = Math.sqrt(dot(normal, normal));
        if (normalLength == 0.0 || Math.abs(normal[2]) == normalLength) {
            // No length, or the route runs along the equator: it never leaves the latitude of its ends.
            return ends;
        }

        // The circle's most northern point: the North Pole direction with its part along the normal removed.
        double[] towardsPole = {0.0, 0.0, 1.0};
        double alongNormal = dot(towardsPole, normal) / dot(normal, normal);
        double[] northernmost = normalise(new double[] {
            -alongNormal * normal[0], -alongNormal * normal[1], 1.0 - alongNormal * normal[2]});
        double[] southernmost = {-northernmost[0], -northernmost[1], -northernmost[2]};

        // Only the latitude of these points can widen the box: their longitude is between the ends'.
        BoundingBox bounds = ends;
        if (liesBetween(northernmost, a, b, normal)) {
            bounds = bounds.including(new GeoPoint(latitudeOf(northernmost), start.longitude()));
        }
        if (liesBetween(southernmost, a, b, normal)) {
            bounds = bounds.including(new GeoPoint(latitudeOf(southernmost), start.longitude()));
        }
        return bounds;
    }

    /**
     * Whether a point on the circle through {@code a} and {@code b} lies on the shorter arc between
     * them: going from {@code a} to the point and from the point to {@code b} both turn the same way
     * as going from {@code a} to {@code b}.
     */
    private static boolean liesBetween(double[] point, double[] a, double[] b, double[] normal) {
        return dot(cross(a, point), normal) >= 0.0 && dot(cross(point, b), normal) >= 0.0;
    }

    private static double[] unitVector(GeoPoint point) {
        double latitude = Math.toRadians(point.latitude());
        double longitude = Math.toRadians(point.longitude());
        return new double[] {
            Math.cos(latitude) * Math.cos(longitude), Math.cos(latitude) * Math.sin(longitude), Math.sin(latitude)};
    }

    private static double latitudeOf(double[] unit) {
        return Math.toDegrees(Math.asin(clampToUnit(unit[2])));
    }

    private static double[] cross(double[] u, double[] v) {
        return new double[] {u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]};
    }

    private static double dot(double[] u, double[] v) {
        return u[0] * v[0] + u[1] * v[1] + u[2] * v[2];
    }

    private static double[] normalise(double[] v) {
        double length = Math.sqrt(dot(v, v));
        return new double[] {v[0] / length, v[1] / length, v[2] / length};
    }

    /** Angle between two points as seen from the Earth's centre, in radians (haversine formula). */
    private static double angularDistance(GeoPoint from, GeoPoint to) {
        double fromLatitude = Math.toRadians(from.latitude());
        double toLatitude = Math.toRadians(to.latitude());
        double halfLatitudeDifference = (toLatitude - fromLatitude) / 2;
        double halfLongitudeDifference = Math.toRadians(to.longitude() - from.longitude()) / 2;

        double haversine = square(Math.sin(halfLatitudeDifference))
                + Math.cos(fromLatitude) * Math.cos(toLatitude) * square(Math.sin(halfLongitudeDifference));
        return 2 * Math.asin(Math.sqrt(clampToUnit(haversine)));
    }

    /** Compass direction to set off in from {@code from} to reach {@code to}, in radians clockwise from north. */
    private static double initialBearing(GeoPoint from, GeoPoint to) {
        double fromLatitude = Math.toRadians(from.latitude());
        double toLatitude = Math.toRadians(to.latitude());
        double longitudeDifference = Math.toRadians(to.longitude() - from.longitude());

        double east = Math.sin(longitudeDifference) * Math.cos(toLatitude);
        double north = Math.cos(fromLatitude) * Math.sin(toLatitude)
                - Math.sin(fromLatitude) * Math.cos(toLatitude) * Math.cos(longitudeDifference);
        return Math.atan2(east, north);
    }

    /** Guards asin and acos against inputs that rounding has pushed a hair outside [-1, 1]. */
    private static double clampToUnit(double value) {
        return Math.max(-1.0, Math.min(1.0, value));
    }

    private static double square(double value) {
        return value * value;
    }
}
