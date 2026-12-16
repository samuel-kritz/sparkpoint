package io.github.samuelkritz.sparkpoint.propagation;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.chain.NodeId;
import io.github.samuelkritz.sparkpoint.chain.Route;
import io.github.samuelkritz.sparkpoint.chain.SupplyChain;
import io.github.samuelkritz.sparkpoint.rule.NodeRule;
import io.github.samuelkritz.sparkpoint.rule.Observations;
import io.github.samuelkritz.sparkpoint.rule.RouteRule;
import io.github.samuelkritz.sparkpoint.rule.RuleSet;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Reason;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed.Cause;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Evaluates a whole chain: runs every rule, then carries problems downstream as delays.
 *
 * <ol>
 *   <li>Observations older than the rule set's age limits, by the clock, are dropped, so no rule sees
 *       them.
 *   <li>Every route rule runs on every route, and every node rule on every node. A node's direct
 *       assessment is its rules' results combined, in the rule set's order.
 *   <li>Nodes are visited upstream first, so each node's feeders are finished before it. For each
 *       inbound route, a disrupted route, or a disrupted or delayed node at its start, adds an
 *       {@link UpstreamDelayed} reason, which makes the node at least DELAYED.
 *   <li>The delay through a route is the delay already at its start (zero if none) plus the hours the
 *       route adds when cut off. So a node's delay is the longest re-ship path from any problem
 *       upstream of it.
 * </ol>
 *
 * <p>WATCH and missing data stay at the node where they were found.
 */
public final class ChainEvaluator {

    private final RuleSet rules;
    private final Clock clock;

    public ChainEvaluator(RuleSet rules, Clock clock) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public ChainEvaluation evaluate(SupplyChain chain, Observations observations) {
        Objects.requireNonNull(chain, "chain");
        Objects.requireNonNull(observations, "observations");
        Observations current = rules.observationAgeLimits().currentAt(clock.instant(), observations);

        Map<NodeId, List<RouteStatus>> inboundByNode = new HashMap<>();
        List<RouteStatus> routes = new ArrayList<>();
        for (Route route : chain.routes()) {
            RouteStatus status = new RouteStatus(route, assessRoute(chain, route, current));
            routes.add(status);
            inboundByNode.computeIfAbsent(route.to(), id -> new ArrayList<>()).add(status);
        }

        Map<NodeId, NodeStatus> finished = new HashMap<>();
        for (Node node : chain.upstreamFirst()) {
            List<Reason> reasons = new ArrayList<>();
            Assessment direct = assessNode(node, current);
            reasons.addAll(direct.reasons());
            for (RouteStatus inbound : inboundByNode.getOrDefault(node.id(), List.of())) {
                reasons.addAll(problemsArrivingBy(inbound, finished.get(inbound.route().from())));
            }
            finished.put(node.id(), new NodeStatus(node, new Assessment(reasons, direct.missingData())));
        }

        List<NodeStatus> nodes = chain.nodes().stream().map(node -> finished.get(node.id())).toList();
        return new ChainEvaluation(nodes, routes);
    }

    private Assessment assessNode(Node node, Observations observations) {
        List<Assessment> results = new ArrayList<>();
        for (NodeRule rule : rules.nodeRules()) {
            results.add(rule.evaluate(node, observations));
        }
        return Assessment.combine(results);
    }

    private Assessment assessRoute(SupplyChain chain, Route route, Observations observations) {
        // The chain has checked that both ends exist.
        Node from = chain.node(route.from()).orElseThrow();
        Node to = chain.node(route.to()).orElseThrow();
        List<Assessment> results = new ArrayList<>();
        for (RouteRule rule : rules.routeRules()) {
            results.add(rule.evaluate(from, to, observations));
        }
        return Assessment.combine(results);
    }

    /** The delay reasons one inbound route brings, given the finished status of the node it starts from. */
    private static List<Reason> problemsArrivingBy(RouteStatus inbound, NodeStatus upstream) {
        Route route = inbound.route();
        double delay = upstream.delayHours().orElse(0.0) + route.delayIfCutOffHours();
        List<Reason> reasons = new ArrayList<>();
        if (inbound.status() == Status.DISRUPTED) {
            reasons.add(new UpstreamDelayed(route, Cause.ROUTE_DISRUPTED, delay));
        }
        switch (upstream.status()) {
            case DISRUPTED -> reasons.add(new UpstreamDelayed(route, Cause.UPSTREAM_DISRUPTED, delay));
            case DELAYED -> reasons.add(new UpstreamDelayed(route, Cause.UPSTREAM_DELAYED, delay));
            case WATCH, CLEAR -> {
                // WATCH does not spread downstream (PLAN.md section 3).
            }
        }
        return reasons;
    }
}
