package io.github.samuelkritz.sparkpoint.propagation;

import io.github.samuelkritz.sparkpoint.chain.NodeId;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;

/**
 * The result of evaluating a whole chain once: every node and route with its status and reasons,
 * and a summary.
 *
 * @param nodes  every node, in the order the chain lists them
 * @param routes every route, in the order the chain lists them
 */
public record ChainEvaluation(List<NodeStatus> nodes, List<RouteStatus> routes) {

    public ChainEvaluation {
        nodes = List.copyOf(Objects.requireNonNull(nodes, "nodes"));
        routes = List.copyOf(Objects.requireNonNull(routes, "routes"));
    }

    /**
     * The status of one node.
     *
     * @throws IllegalArgumentException if the node is not in the chain
     */
    public NodeStatus node(NodeId id) {
        return nodes.stream()
                .filter(status -> status.node().id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no node '" + id + "' in this evaluation"));
    }

    /**
     * The status of the route between two nodes.
     *
     * @throws IllegalArgumentException if there is no such route in the chain
     */
    public RouteStatus route(NodeId from, NodeId to) {
        return routes.stream()
                .filter(status -> status.route().from().equals(from) && status.route().to().equals(to))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "no route " + from + " -> " + to + " in this evaluation"));
    }

    /** How much of the chain is affected. */
    public ChainImpact impact() {
        int disrupted = 0;
        int delayed = 0;
        int watch = 0;
        int clear = 0;
        int incomplete = 0;
        OptionalDouble longestDelay = OptionalDouble.empty();
        for (NodeStatus node : nodes) {
            switch (node.status()) {
                case DISRUPTED -> disrupted++;
                case DELAYED -> delayed++;
                case WATCH -> watch++;
                case CLEAR -> clear++;
            }
            if (!node.assessment().isComplete()) {
                incomplete++;
            }
            OptionalDouble delay = node.delayHours();
            if (delay.isPresent() && (longestDelay.isEmpty() || delay.getAsDouble() > longestDelay.getAsDouble())) {
                longestDelay = delay;
            }
        }
        return new ChainImpact(nodes.size(), disrupted, delayed, watch, clear, incomplete, longestDelay);
    }
}
