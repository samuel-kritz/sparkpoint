package io.github.samuelkritz.sparkpoint.source;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.chain.NodeId;
import io.github.samuelkritz.sparkpoint.chain.Route;
import io.github.samuelkritz.sparkpoint.chain.SupplyChain;
import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.geo.GreatCircle;
import io.github.samuelkritz.sparkpoint.rule.RuleSet;
import java.util.Objects;

/**
 * The area of interest: the box observations are fetched for.
 *
 * <p>It is the smallest box around every node and every route of the supply chain, padded by the
 * farthest any rule looks. Any observation outside it is too far from every node and route to change
 * a rule's result, so nothing outside it needs fetching.
 */
public final class AreaOfInterest {

    private AreaOfInterest() {}

    /**
     * @throws IllegalArgumentException if the area would cross the antimeridian (180 degrees
     *     longitude) or reach a pole, which are not supported
     */
    public static BoundingBox of(SupplyChain chain, RuleSet rules) {
        Objects.requireNonNull(chain, "chain");
        Objects.requireNonNull(rules, "rules");

        // A chain always has at least one node, so the first one starts the box.
        BoundingBox around = BoundingBox.around(chain.nodes().getFirst().location());
        for (Node node : chain.nodes()) {
            around = around.including(node.location());
        }
        for (Route route : chain.routes()) {
            around = around.including(
                    GreatCircle.boundsOf(locationOf(chain, route.from()), locationOf(chain, route.to())));
        }
        return around.paddedBy(rules.reachKm());
    }

    private static GeoPoint locationOf(SupplyChain chain, NodeId id) {
        // Every route's ends are nodes of the chain: SupplyChain checks that when it is built.
        return chain.node(id).orElseThrow().location();
    }
}
