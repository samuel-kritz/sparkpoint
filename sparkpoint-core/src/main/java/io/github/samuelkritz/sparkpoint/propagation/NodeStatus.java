package io.github.samuelkritz.sparkpoint.propagation;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed;
import java.util.Objects;
import java.util.OptionalDouble;

/**
 * How one node is doing once problems upstream are taken into account.
 *
 * <p>Like the status, the delay is worked out from the reasons rather than stored beside them, so
 * the two can never disagree.
 *
 * @param node       the node
 * @param assessment the node's own reasons and missing data, then one {@link UpstreamDelayed} for
 *                   each problem that reaches it
 */
public record NodeStatus(Node node, Assessment assessment) {

    public NodeStatus {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(assessment, "assessment");
    }

    /** The most severe status among the node's own reasons and the problems that reach it. */
    public Status status() {
        return assessment.status();
    }

    /**
     * The longest estimated delay among the problems that reach this node, or empty if none does.
     * Present for a node that is disrupted itself when it is also downstream of a problem.
     */
    public OptionalDouble delayHours() {
        return assessment.reasons().stream()
                .filter(UpstreamDelayed.class::isInstance)
                .mapToDouble(reason -> ((UpstreamDelayed) reason).delayHours())
                .max();
    }
}
