package io.github.samuelkritz.sparkpoint.geo;

import java.util.Objects;

/**
 * A latitude/longitude rectangle, edges included: everything from {@code south} to {@code north}
 * and from {@code west} to {@code east}, in decimal degrees.
 *
 * <p>A box may not cross the antimeridian (180 degrees longitude), so {@code west} is never east of
 * {@code east}. Both data sources cover the United States, where nothing comes near it, and keeping
 * {@code west <= east} means a box is always one rectangle rather than two.
 *
 * @param south southern edge, from -90 to 90
 * @param west  western edge, from -180 to 180
 * @param north northern edge, no further south than {@code south}
 * @param east  eastern edge, no further west than {@code west}
 */
public record BoundingBox(double south, double west, double north, double east) {

    /**
     * @throws IllegalArgumentException if an edge is out of range or not a number, the south edge is
     *     north of the north edge, or the west edge is east of the east edge
     */
    public BoundingBox {
        // GeoPoint checks the ranges and rejects NaN.
        new GeoPoint(south, west);
        new GeoPoint(north, east);
        if (south > north) {
            throw new IllegalArgumentException(
                    "the south edge (" + south + ") cannot be north of the north edge (" + north + ")");
        }
        if (west > east) {
            throw new IllegalArgumentException("the west edge (" + west + ") is east of the east edge (" + east
                    + "); a box that crosses the antimeridian (180 degrees longitude) is not supported");
        }
    }

    /** The box containing just one point. */
    public static BoundingBox around(GeoPoint point) {
        Objects.requireNonNull(point, "point");
        return new BoundingBox(point.latitude(), point.longitude(), point.latitude(), point.longitude());
    }

    /** Whether the point is inside the box or on its edge. */
    public boolean contains(GeoPoint point) {
        Objects.requireNonNull(point, "point");
        return point.latitude() >= south && point.latitude() <= north
                && point.longitude() >= west && point.longitude() <= east;
    }

    /** The smallest box containing both this box and the point. */
    public BoundingBox including(GeoPoint point) {
        return including(around(point));
    }

    /** The smallest box containing both boxes. */
    public BoundingBox including(BoundingBox other) {
        Objects.requireNonNull(other, "other");
        return new BoundingBox(
                Math.min(south, other.south),
                Math.min(west, other.west),
                Math.max(north, other.north),
                Math.max(east, other.east));
    }

    /**
     * The smallest box containing every point within {@code km} kilometres of this box.
     *
     * <p>Latitude grows by {@code km / R} on each side. Longitude grows by the most a circle of that
     * radius can span, which is at the edge nearest a pole, where degrees of longitude are shortest:
     * {@code asin(sin(km / R) / cos(latitude))}. Padding the whole box by that much is slightly
     * more than the edge further from the pole needs, which is harmless for fetching observations.
     *
     * @throws IllegalArgumentException if {@code km} is negative or not a finite number, or the
     *     padded box would reach a pole or cross the antimeridian
     */
    public BoundingBox paddedBy(double km) {
        // Negated so that NaN, which fails every comparison, is rejected too.
        if (!(km >= 0.0 && km < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("padding must be zero or more kilometres, but was " + km);
        }
        double angle = km / GreatCircle.EARTH_RADIUS_KM;
        double latitudePadding = Math.toDegrees(angle);
        double paddedSouth = south - latitudePadding;
        double paddedNorth = north + latitudePadding;
        // At or past a pole every longitude is within reach, so no rectangle short of the world fits.
        if (paddedNorth >= 90.0) {
            throw new IllegalArgumentException(describe(km) + " would reach the North Pole, which is not supported");
        }
        if (paddedSouth <= -90.0) {
            throw new IllegalArgumentException(describe(km) + " would reach the South Pole, which is not supported");
        }

        double latitudeNearestPole = Math.toRadians(Math.max(Math.abs(south), Math.abs(north)));
        double longitudePadding = Math.toDegrees(Math.asin(Math.sin(angle) / Math.cos(latitudeNearestPole)));
        double paddedWest = west - longitudePadding;
        double paddedEast = east + longitudePadding;
        if (paddedWest < -180.0 || paddedEast > 180.0) {
            throw new IllegalArgumentException(describe(km)
                    + " would cross the antimeridian (180 degrees longitude), which is not supported");
        }
        return new BoundingBox(paddedSouth, paddedWest, paddedNorth, paddedEast);
    }

    private String describe(double km) {
        return "padding the box " + this + " by " + km + " km";
    }
}
