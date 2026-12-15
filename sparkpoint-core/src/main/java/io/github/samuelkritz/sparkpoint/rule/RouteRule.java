package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.status.Assessment;

/**
 * A rule about the journey between two nodes. It is its own interface because a route has two ends
 * rather than one location.
 */
public interface RouteRule {

    /** The rule's name as the user sees it, used in every reason and gap it reports. */
    String name();

    /**
     * How far from any part of a route, in kilometres, this rule looks for observations.
     * Observations further away can never change its result.
     */
    double reachKm();

    /** Judges the route from {@code from} to {@code to} against the observations. */
    Assessment evaluate(Node from, Node to, Observations observations);
}
