package io.github.samuelkritz.sparkpoint.rule;

import java.util.List;
import java.util.Objects;
import java.util.stream.DoubleStream;

/**
 * The rules to apply, as read from a rules file: those that judge nodes, those that judge routes,
 * and how old an observation may be before all of them ignore it. Propagation runs every node rule
 * on every node and every route rule on every route, on the observations still current.
 *
 * @param nodeRules            rules about single places, in the order their reasons are listed
 * @param routeRules           rules about the journeys between places
 * @param observationAgeLimits how old an observation may be and still be used by any rule
 */
public record RuleSet(List<NodeRule> nodeRules, List<RouteRule> routeRules, ObservationAgeLimits observationAgeLimits) {

    public RuleSet {
        nodeRules = List.copyOf(Objects.requireNonNull(nodeRules, "nodeRules"));
        routeRules = List.copyOf(Objects.requireNonNull(routeRules, "routeRules"));
        Objects.requireNonNull(observationAgeLimits, "observationAgeLimits");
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
