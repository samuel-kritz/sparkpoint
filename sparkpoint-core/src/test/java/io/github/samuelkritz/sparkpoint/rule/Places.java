package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.chain.NodeId;
import io.github.samuelkritz.sparkpoint.chain.NodeType;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;

/**
 * Places at known distances, worked out by hand rather than by the code under test.
 *
 * <p>On a sphere, moving along a meridian (due north) covers exactly {@code R * Δlatitude} in
 * radians, so a point {@code d} km north of another is {@code d / KM_PER_DEGREE} degrees of latitude
 * further north. The same holds moving along the equator.
 */
final class Places {

    /** Kilometres per degree along a meridian or the equator, for the mean radius 6371.0088 km. */
    static final double KM_PER_DEGREE = 6371.0088 * Math.PI / 180.0;

    /** A node near Chico, California. */
    static final GeoPoint ORCHARD = new GeoPoint(39.7285, -121.8375);

    private Places() {}

    static GeoPoint north(GeoPoint from, double km) {
        return new GeoPoint(from.latitude() + km / KM_PER_DEGREE, from.longitude());
    }

    static Node node(String id, GeoPoint location) {
        return new Node(new NodeId(id), id, NodeType.OTHER, location);
    }
}
