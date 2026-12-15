package io.github.samuelkritz.sparkpoint.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.within;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.chain.NodeId;
import io.github.samuelkritz.sparkpoint.chain.NodeType;
import io.github.samuelkritz.sparkpoint.chain.Route;
import io.github.samuelkritz.sparkpoint.chain.SupplyChain;
import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.rule.AqiForecastRule;
import io.github.samuelkritz.sparkpoint.rule.AqiThresholdRule;
import io.github.samuelkritz.sparkpoint.rule.FireProximityRule;
import io.github.samuelkritz.sparkpoint.rule.ObservationAgeLimits;
import io.github.samuelkritz.sparkpoint.rule.RouteFireProximityRule;
import io.github.samuelkritz.sparkpoint.rule.RuleSet;
import java.util.List;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

/**
 * Expected edges were computed separately with spherical trigonometry (see {@code BoundingBoxTest}
 * and {@code GreatCircleTest} for the formulas), not with the code under test.
 */
class AreaOfInterestTest {

    private static final Offset<Double> TINY = within(1e-8);

    /** The recommended rules from samples/rules.xml. The forecast range, 100 km, is the farthest. */
    private static final RuleSet RECOMMENDED = new RuleSet(
            List.of(new FireProximityRule(25.0, 5.0, Confidence.NOMINAL),
                    new AqiThresholdRule(101, 201, 50.0),
                    new AqiForecastRule(101, 100.0)),
            List.of(new RouteFireProximityRule(5.0, Confidence.NOMINAL)),
            new ObservationAgeLimits(24, 3));

    private static final RuleSet NO_RULES = new RuleSet(List.of(), List.of(), new ObservationAgeLimits(24, 3));

    @Test
    void coversEveryNodePaddedByTheFarthestAnyRuleLooks() {
        SupplyChain chain = SupplyChain.of(
                List.of(node("orchard", 39.0, -122.0), node("huller", 39.5, -121.5)),
                List.of(route("orchard", "huller")));

        BoundingBox area = AreaOfInterest.of(chain, RECOMMENDED);

        // 100 km is 0.8993204 degrees of latitude, and asin(sin(100 / R) / cos(39.5)) = 1.1655220
        // degrees of longitude at the box's northern edge, the edge nearest the pole.
        assertThat(area.south()).isCloseTo(39.0 - 0.899320363724538, TINY);
        assertThat(area.north()).isCloseTo(39.5 + 0.899320363724538, TINY);
        assertThat(area.west()).isCloseTo(-122.0 - 1.1655220435312277, TINY);
        assertThat(area.east()).isCloseTo(-121.5 + 1.1655220435312277, TINY);
    }

    @Test
    void includesTheBulgeOfARoute() {
        // An east-west route at 40 north peaks at 40.1075978 halfway along, beyond both its ends.
        SupplyChain chain = SupplyChain.of(
                List.of(node("west", 40.0, -125.0), node("east", 40.0, -115.0)),
                List.of(route("west", "east")));

        BoundingBox area = AreaOfInterest.of(chain, NO_RULES);

        assertThat(area.north()).isCloseTo(40.107597848325554, TINY);
        assertThat(area.south()).isEqualTo(40.0);
    }

    @Test
    void aSingleNodeWithNoRulesIsJustThatPlace() {
        SupplyChain chain = SupplyChain.of(List.of(node("only", 39.0, -122.0)), List.of());

        assertThat(AreaOfInterest.of(chain, NO_RULES)).isEqualTo(BoundingBox.around(new GeoPoint(39.0, -122.0)));
    }

    @Test
    void rejectsAChainWhoseRouteCrossesTheAntimeridian() {
        SupplyChain chain = SupplyChain.of(
                List.of(node("tokyo", 35.7, 139.7), node("anchorage", 61.2, -149.9)),
                List.of(route("tokyo", "anchorage")));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> AreaOfInterest.of(chain, RECOMMENDED))
                .withMessageContaining("antimeridian");
    }

    @Test
    void rejectsMissingArguments() {
        SupplyChain chain = SupplyChain.of(List.of(node("only", 39.0, -122.0)), List.of());

        assertThatNullPointerException().isThrownBy(() -> AreaOfInterest.of(null, NO_RULES));
        assertThatNullPointerException().isThrownBy(() -> AreaOfInterest.of(chain, null));
    }

    private static Node node(String id, double latitude, double longitude) {
        return new Node(new NodeId(id), id, NodeType.OTHER, new GeoPoint(latitude, longitude));
    }

    private static Route route(String from, String to) {
        return new Route(new NodeId(from), new NodeId(to), 2.0);
    }
}
