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

    /** Judges the route from {@code from} to {@code to} against the observations. */
    Assessment evaluate(Node from, Node to, Observations observations);
}
