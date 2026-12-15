package io.github.samuelkritz.sparkpoint.rule;

import java.util.List;
import java.util.Objects;
import java.util.stream.DoubleStream;

/**
 * The rules to apply, as read from a rules file: those that judge nodes and those that judge
 * routes. Propagation runs every node rule on every node and every route rule on every route.
 *
 * @param nodeRules  rules about single places, in the order their reasons are listed
 * @param routeRules rules about the journeys between places
 */
public record RuleSet(List<NodeRule> nodeRules, List<RouteRule> routeRules) {

    public RuleSet {
        nodeRules = List.copyOf(Objects.requireNonNull(nodeRules, "nodeRules"));
        routeRules = List.copyOf(Objects.requireNonNull(routeRules, "routeRules"));
    }

    /**
     * The farthest, in kilometres, that any of these rules looks for observations; zero if there
     * are no rules.
     */
    public double reachKm() {
        return DoubleStream.concat(
                        nodeRules.stream().mapToDouble(NodeRule::reachKm),
                        routeRules.stream().mapToDouble(RouteRule::reachKm))
                .max()
                .orElse(0.0);
    }
}
