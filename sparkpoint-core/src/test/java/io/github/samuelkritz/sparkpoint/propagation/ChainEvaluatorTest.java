package io.github.samuelkritz.sparkpoint.propagation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.chain.NodeId;
import io.github.samuelkritz.sparkpoint.chain.NodeType;
import io.github.samuelkritz.sparkpoint.chain.Route;
import io.github.samuelkritz.sparkpoint.chain.SupplyChain;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import io.github.samuelkritz.sparkpoint.rule.FireProximityRule;
import io.github.samuelkritz.sparkpoint.rule.NodeRule;
import io.github.samuelkritz.sparkpoint.rule.ObservationAgeLimits;
import io.github.samuelkritz.sparkpoint.rule.Observations;
import io.github.samuelkritz.sparkpoint.rule.RouteFireProximityRule;
import io.github.samuelkritz.sparkpoint.rule.RouteRule;
import io.github.samuelkritz.sparkpoint.rule.RuleSet;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.MissingData;
import io.github.samuelkritz.sparkpoint.status.Reason;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed.Cause;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// The rules here are hand-written fakes that disrupt or watch the nodes and routes a test names, so
// each test is about propagation alone. The real rules have their own tests.
//
// The chain mirrors samples/almond-chain.xml, with transit hours picked so the sums are easy to check:
//
//                  24 h          2 h
//          bees ------> chico ------\           3 h               2 h             2 h
//            \                       >-- huller ------> processor -----> cold-store -----> port
//             \--------> vina -------/                     \
//                  24 h          3 h                        \-----> restaurant
//                                                              2 h
class ChainEvaluatorTest {

    private static final Instant PASS = Instant.parse("2024-07-25T09:42:00Z");
    private static final Observations NO_OBSERVATIONS = new Observations(List.of(), List.of());
    private static final ObservationAgeLimits AGE_LIMITS = new ObservationAgeLimits(24, 3);
    private static final Clock AT_PASS = Clock.fixed(PASS, ZoneOffset.UTC);

    private static final List<Node> NODES = List.of(
            node("bees"), node("chico"), node("vina"), node("huller"),
            node("processor"), node("cold-store"), node("port"), node("restaurant"));

    private static final Route BEES_CHICO = route("bees", "chico", 24);
    private static final Route BEES_VINA = route("bees", "vina", 24);
    private static final Route CHICO_HULLER = route("chico", "huller", 2);
    private static final Route VINA_HULLER = route("vina", "huller", 3);
    private static final Route HULLER_PROCESSOR = route("huller", "processor", 3);
    private static final Route PROCESSOR_COLD_STORE = route("processor", "cold-store", 2);
    private static final Route COLD_STORE_PORT = route("cold-store", "port", 2);
    private static final Route PROCESSOR_RESTAURANT = route("processor", "restaurant", 2);

    private static final List<Route> ROUTES = List.of(
            BEES_CHICO, BEES_VINA, CHICO_HULLER, VINA_HULLER,
            HULLER_PROCESSOR, PROCESSOR_COLD_STORE, COLD_STORE_PORT, PROCESSOR_RESTAURANT);

    private static final SupplyChain ALMONDS = SupplyChain.of(NODES, ROUTES);

    @Nested
    class WithNothingWrong {

        private final ChainEvaluation evaluation = evaluate(ALMONDS, nodeRule("fire", Map.of()));

        @Test
        void everyNodeIsClearWithNoDelay() {
            assertThat(evaluation.nodes()).allSatisfy(node -> {
                assertThat(node.status()).isEqualTo(Status.CLEAR);
                assertThat(node.delayHours()).isEmpty();
            });
        }

        @Test
        void listsTheNodesInTheChainsOrder() {
            assertThat(evaluation.nodes()).extracting(NodeStatus::node).containsExactlyElementsOf(NODES);
        }

        @Test
        void listsTheRoutesInTheChainsOrder() {
            assertThat(evaluation.routes()).extracting(RouteStatus::route).containsExactlyElementsOf(ROUTES);
            assertThat(evaluation.routes()).allSatisfy(route -> assertThat(route.status()).isEqualTo(Status.CLEAR));
        }

        @Test
        void nothingIsAffected() {
            assertThat(evaluation.impact())
                    .isEqualTo(new ChainImpact(8, 0, 0, 0, 8, 0, OptionalDouble.empty()));
            assertThat(evaluation.impact().affected()).isZero();
        }
    }

    @Nested
    class ADisruptedNode {

        // Chico is disrupted. Everything that depends on it is delayed by the time to re-ship from
        // Chico: huller 2; processor 2 + 3 = 5; cold store 5 + 2 = 7; port 7 + 2 = 9; restaurant 5 + 2 = 7.
        private final ChainEvaluation evaluation =
                evaluate(ALMONDS, nodeRule("fire", Map.of("chico", Status.DISRUPTED)));

        @Test
        void isDisruptedItselfWithNoDelay() {
            assertThat(evaluation.node(id("chico")).status()).isEqualTo(Status.DISRUPTED);
            assertThat(evaluation.node(id("chico")).delayHours()).isEmpty();
        }

        @Test
        void delaysTheNodeItFeedsByTheRouteTransitTime() {
            NodeStatus huller = evaluation.node(id("huller"));

            assertThat(huller.status()).isEqualTo(Status.DELAYED);
            assertThat(huller.delayHours()).hasValue(2.0);
            assertThat(huller.assessment().reasons())
                    .containsExactly(new UpstreamDelayed(CHICO_HULLER, Cause.UPSTREAM_DISRUPTED, 2.0));
        }

        @Test
        void delaysEveryNodeFurtherDownstreamByTheTransitTimesAddedUp() {
            assertThat(delayOf(evaluation, "processor")).isEqualTo(5.0);
            assertThat(delayOf(evaluation, "cold-store")).isEqualTo(7.0);
            assertThat(delayOf(evaluation, "port")).isEqualTo(9.0);
            assertThat(delayOf(evaluation, "restaurant")).isEqualTo(7.0);
        }

        @Test
        void aNodeFurtherDownstreamNamesTheDelayedNodeThatFeedsIt() {
            assertThat(evaluation.node(id("processor")).assessment().reasons())
                    .containsExactly(new UpstreamDelayed(HULLER_PROCESSOR, Cause.UPSTREAM_DELAYED, 5.0));
        }

        @Test
        void leavesNodesUpstreamAndBesideItAlone() {
            assertThat(evaluation.node(id("bees")).status()).isEqualTo(Status.CLEAR);
            assertThat(evaluation.node(id("vina")).status()).isEqualTo(Status.CLEAR);
        }

        @Test
        void isSummedUpAsOneDisruptedAndFiveDelayed() {
            assertThat(evaluation.impact())
                    .isEqualTo(new ChainImpact(8, 1, 5, 0, 2, 0, OptionalDouble.of(9.0)));
            assertThat(evaluation.impact().affected()).isEqualTo(6);
        }
    }

    @Nested
    class TwoPathsFromOneProblem {

        // The bees are disrupted. The huller is reached two ways: through Chico (24 + 2 = 26) and
        // through Vina (24 + 3 = 27). The slower path decides, and both are listed as reasons.
        private final ChainEvaluation evaluation =
                evaluate(ALMONDS, nodeRule("fire", Map.of("bees", Status.DISRUPTED)));

        @Test
        void theSlowerPathDecidesTheDelay() {
            assertThat(delayOf(evaluation, "huller")).isEqualTo(27.0);
        }

        @Test
        void eachPathIsAReason() {
            assertThat(evaluation.node(id("huller")).assessment().reasons())
                    .containsExactly(
                            new UpstreamDelayed(CHICO_HULLER, Cause.UPSTREAM_DELAYED, 26.0),
                            new UpstreamDelayed(VINA_HULLER, Cause.UPSTREAM_DELAYED, 27.0));
        }

        @Test
        void theSlowerPathCarriesOnDownstream() {
            // 27 + 3 = 30 at the processor, then 30 + 2 + 2 = 34 at the port.
            assertThat(delayOf(evaluation, "processor")).isEqualTo(30.0);
            assertThat(delayOf(evaluation, "port")).isEqualTo(34.0);
            assertThat(evaluation.impact().longestDelayHours()).hasValue(34.0);
        }
    }

    @Nested
    class ARouteWithADelayEstimate {

        // The user says losing the huller's output costs 48 hours (finding another huller), not the
        // 3-hour drive. Chico disrupted: processor 2 + 48 = 50; restaurant 50 + 2 = 52.
        private final Route slowToReplace =
                new Route(id("huller"), id("processor"), 3.0, OptionalDouble.of(48.0));
        private final SupplyChain chain = SupplyChain.of(
                NODES, ROUTES.stream().map(r -> r.equals(HULLER_PROCESSOR) ? slowToReplace : r).toList());
        private final ChainEvaluation evaluation =
                evaluate(chain, nodeRule("fire", Map.of("chico", Status.DISRUPTED)));

        @Test
        void usesTheEstimateInsteadOfTheTransitTime() {
            assertThat(delayOf(evaluation, "processor")).isEqualTo(50.0);
            assertThat(delayOf(evaluation, "restaurant")).isEqualTo(52.0);
        }

        @Test
        void leavesTheOtherRoutesOnTheirTransitTimes() {
            assertThat(delayOf(evaluation, "huller")).isEqualTo(2.0);
        }
    }

    @Nested
    class ADisruptedRoute {

        // A fire beside the road from the processor to the restaurant. The restaurant is delayed by
        // that route's 2 hours; the processor at its start is not affected.
        private final ChainEvaluation evaluation =
                evaluate(ALMONDS, List.of(), List.of(routeRule(Set.of(PROCESSOR_RESTAURANT))));

        @Test
        void isDisruptedAndKeepsItsReasons() {
            RouteStatus route = evaluation.route(id("processor"), id("restaurant"));

            assertThat(route.status()).isEqualTo(Status.DISRUPTED);
            assertThat(route.assessment().reasons()).singleElement().isInstanceOf(ThresholdCrossed.class);
        }

        @Test
        void delaysTheNodeAtItsEnd() {
            NodeStatus restaurant = evaluation.node(id("restaurant"));

            assertThat(restaurant.status()).isEqualTo(Status.DELAYED);
            assertThat(restaurant.assessment().reasons())
                    .containsExactly(new UpstreamDelayed(PROCESSOR_RESTAURANT, Cause.ROUTE_DISRUPTED, 2.0));
        }

        @Test
        void leavesTheNodeAtItsStartAndTheOtherRoutesAlone() {
            assertThat(evaluation.node(id("processor")).status()).isEqualTo(Status.CLEAR);
            assertThat(evaluation.node(id("port")).status()).isEqualTo(Status.CLEAR);
            assertThat(evaluation.route(id("processor"), id("cold-store")).status()).isEqualTo(Status.CLEAR);
        }

        @Test
        void addsToADelayAlreadyComingFromUpstream() {
            // Chico disrupted too: the processor is 5 hours late, so the restaurant is 5 + 2 = 7, and
            // both problems on its one inbound route are listed.
            ChainEvaluation both = evaluate(
                    ALMONDS,
                    List.of(nodeRule("fire", Map.of("chico", Status.DISRUPTED))),
                    List.of(routeRule(Set.of(PROCESSOR_RESTAURANT))));

            assertThat(both.node(id("restaurant")).assessment().reasons())
                    .containsExactly(
                            new UpstreamDelayed(PROCESSOR_RESTAURANT, Cause.ROUTE_DISRUPTED, 7.0),
                            new UpstreamDelayed(PROCESSOR_RESTAURANT, Cause.UPSTREAM_DELAYED, 7.0));
        }
    }

    @Nested
    class AWatch {

        private final ChainEvaluation evaluation =
                evaluate(ALMONDS, nodeRule("fire", Map.of("chico", Status.WATCH)));

        @Test
        void staysAtItsNode() {
            assertThat(evaluation.node(id("chico")).status()).isEqualTo(Status.WATCH);
            assertThat(evaluation.node(id("huller")).status()).isEqualTo(Status.CLEAR);
        }

        @Test
        void isCountedButNotAffected() {
            assertThat(evaluation.impact()).isEqualTo(new ChainImpact(8, 0, 0, 1, 7, 0, OptionalDouble.empty()));
            assertThat(evaluation.impact().affected()).isZero();
        }
    }

    @Nested
    class ANodeThatIsDisruptedAndDownstreamOfADisruption {

        // Chico and the huller are both disrupted. The huller stays DISRUPTED, the more severe status,
        // and still lists the 2-hour delay from Chico. The processor counts from the furthest problem:
        // 2 + 3 = 5, not just the 3 hours from the huller.
        private final ChainEvaluation evaluation = evaluate(
                ALMONDS, nodeRule("fire", Map.of("chico", Status.DISRUPTED, "huller", Status.DISRUPTED)));

        @Test
        void keepsTheMoreSevereStatusAndEveryReason() {
            NodeStatus huller = evaluation.node(id("huller"));

            assertThat(huller.status()).isEqualTo(Status.DISRUPTED);
            assertThat(huller.assessment().reasons())
                    .hasSize(2)
                    .first()
                    .isInstanceOf(ThresholdCrossed.class);
            assertThat(huller.assessment().reasons().get(1))
                    .isEqualTo(new UpstreamDelayed(CHICO_HULLER, Cause.UPSTREAM_DISRUPTED, 2.0));
            assertThat(huller.delayHours()).hasValue(2.0);
        }

        @Test
        void passesTheLongerPathOnDownstream() {
            assertThat(evaluation.node(id("processor")).assessment().reasons())
                    .containsExactly(new UpstreamDelayed(HULLER_PROCESSOR, Cause.UPSTREAM_DISRUPTED, 5.0));
        }

        @Test
        void isCountedOnceAsDisrupted() {
            assertThat(evaluation.impact().disrupted()).isEqualTo(2);
            assertThat(evaluation.impact().delayed()).isEqualTo(4);
        }
    }

    @Nested
    class CombiningRules {

        @Test
        void listsEachRulesReasonsInTheRuleSetsOrderThenTheUpstreamOnes() {
            ChainEvaluation evaluation = evaluate(
                    ALMONDS,
                    List.of(nodeRule("smoke", Map.of("huller", Status.WATCH)),
                            nodeRule("fire", Map.of("chico", Status.DISRUPTED, "huller", Status.WATCH))),
                    List.of());

            List<Reason> reasons = evaluation.node(id("huller")).assessment().reasons();

            assertThat(reasons).hasSize(3);
            assertThat(((ThresholdCrossed) reasons.get(0)).rule()).isEqualTo("smoke");
            assertThat(((ThresholdCrossed) reasons.get(1)).rule()).isEqualTo("fire");
            assertThat(reasons.get(2)).isInstanceOf(UpstreamDelayed.class);
            assertThat(evaluation.node(id("huller")).status()).isEqualTo(Status.DELAYED);
        }

        @Test
        void keepsMissingDataAtTheNodeWhereARuleCouldNotRun() {
            ChainEvaluation evaluation = evaluate(
                    ALMONDS,
                    List.of(new FakeNodeRule("air quality", Map.of("chico", Status.DISRUPTED), Set.of("chico"))),
                    List.of());

            assertThat(evaluation.node(id("chico")).assessment().missingData())
                    .containsExactly(new MissingData("air quality", "no monitor near chico"));
            assertThat(evaluation.node(id("huller")).assessment().isComplete()).isTrue();
            assertThat(evaluation.impact().incomplete()).isEqualTo(1);
        }

        @Test
        void combinesEveryRouteRule() {
            ChainEvaluation evaluation = evaluate(
                    ALMONDS,
                    List.of(),
                    List.of(routeRule(Set.of()), routeRule(Set.of(CHICO_HULLER))));

            assertThat(evaluation.route(id("chico"), id("huller")).status()).isEqualTo(Status.DISRUPTED);
        }

        @Test
        void givesEveryRuleTheSameObservations() {
            Observations seen = new Observations(
                    List.of(new FireDetection(new GeoPoint(1, 1), PASS, Confidence.HIGH)), List.of());
            RecordingRules recorder = new RecordingRules();

            recorder.evaluator().evaluate(ALMONDS, seen);

            assertThat(recorder.byNodeRule).hasSize(8).containsOnly(seen);
            assertThat(recorder.byRouteRule).hasSize(8).containsOnly(seen);
        }

        @Test
        void givesTheRulesOnlyObservationsThatAreCurrentByTheClock() {
            // The clock reads PASS; the age limits are 24 hours for fires and 3 hours for air quality.
            FireDetection dayOld = fire(PASS.minus(Duration.ofHours(24)));
            FireDetection tooOld = fire(PASS.minus(Duration.ofHours(25)));
            AirQualityReading measured = reading(PASS.minus(Duration.ofHours(3)), Kind.OBSERVED);
            AirQualityReading oldMeasurement = reading(PASS.minus(Duration.ofHours(4)), Kind.OBSERVED);
            AirQualityReading forecastToday = reading(PASS.minus(Duration.ofHours(9)), Kind.FORECAST);
            AirQualityReading forecastYesterday = reading(PASS.minus(Duration.ofHours(33)), Kind.FORECAST);
            RecordingRules recorder = new RecordingRules();

            recorder.evaluator().evaluate(ALMONDS, new Observations(
                    List.of(dayOld, tooOld),
                    List.of(measured, oldMeasurement, forecastToday, forecastYesterday)));

            Observations current = new Observations(
                    List.of(dayOld), List.of(measured, forecastToday), List.of(oldMeasurement), Map.of());
            assertThat(recorder.byNodeRule).hasSize(8).containsOnly(current);
            assertThat(recorder.byRouteRule).hasSize(8).containsOnly(current);
        }
    }

    @Nested
    class WhenFireDetectionsAreUnavailable {

        // The real fire rules, at the recommended thresholds, and no fire detections because FIRMS was down.
        private final ChainEvaluation evaluation = new ChainEvaluator(
                        new RuleSet(
                                List.of(new FireProximityRule(25.0, 5.0, Confidence.NOMINAL)),
                                List.of(new RouteFireProximityRule(5.0, Confidence.NOMINAL)),
                                AGE_LIMITS),
                        AT_PASS)
                .evaluate(ALMONDS, new Observations(
                        List.of(), List.of(), List.of(),
                        Map.of(ObservationKind.FIRE_DETECTIONS, "FIRMS did not answer")));

        @Test
        void everyNodeReportsMissingDataRatherThanPlainlyClear() {
            for (NodeStatus node : evaluation.nodes()) {
                assertThat(node.assessment().missingData()).as(node.node().id().toString()).containsExactly(
                        new MissingData("fire proximity", "fire detections were unavailable: FIRMS did not answer"));
            }
        }

        @Test
        void everyRouteReportsMissingDataRatherThanPlainlyClear() {
            for (RouteStatus route : evaluation.routes()) {
                assertThat(route.assessment().missingData()).as(route.route().toString()).containsExactly(
                        new MissingData("route fire proximity", "fire detections were unavailable: FIRMS did not answer"));
            }
        }
    }

    @Nested
    class Lookups {

        private final ChainEvaluation evaluation = evaluate(ALMONDS, nodeRule("fire", Map.of()));

        @Test
        void refuseANodeThatIsNotInTheChain() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> evaluation.node(id("nowhere")))
                    .withMessageContaining("nowhere");
        }

        @Test
        void refuseARouteThatIsNotInTheChain() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> evaluation.route(id("bees"), id("port")))
                    .withMessageContaining("bees -> port");
        }
    }

    @Test
    void needsItsInputs() {
        RuleSet noRules = new RuleSet(List.of(), List.of(), AGE_LIMITS);
        ChainEvaluator evaluator = new ChainEvaluator(noRules, AT_PASS);

        assertThatNullPointerException().isThrownBy(() -> new ChainEvaluator(null, AT_PASS));
        assertThatNullPointerException().isThrownBy(() -> new ChainEvaluator(noRules, null));
        assertThatNullPointerException().isThrownBy(() -> evaluator.evaluate(null, NO_OBSERVATIONS));
        assertThatNullPointerException().isThrownBy(() -> evaluator.evaluate(ALMONDS, null));
    }

    @Test
    void aChainOfOneNodeWorks() {
        SupplyChain alone = SupplyChain.of(List.of(node("farm")), List.of());

        ChainEvaluation evaluation = evaluate(alone, nodeRule("fire", Map.of("farm", Status.DISRUPTED)));

        assertThat(evaluation.impact()).isEqualTo(new ChainImpact(1, 1, 0, 0, 0, 0, OptionalDouble.empty()));
    }

    // --- helpers ---

    private static ChainEvaluation evaluate(SupplyChain chain, NodeRule nodeRule) {
        return evaluate(chain, List.of(nodeRule), List.of());
    }

    private static ChainEvaluation evaluate(SupplyChain chain, List<NodeRule> nodeRules, List<RouteRule> routeRules) {
        return new ChainEvaluator(new RuleSet(nodeRules, routeRules, AGE_LIMITS), AT_PASS).evaluate(chain, NO_OBSERVATIONS);
    }

    private static double delayOf(ChainEvaluation evaluation, String node) {
        NodeStatus status = evaluation.node(id(node));
        assertThat(status.status()).as(node).isEqualTo(Status.DELAYED);
        return status.delayHours().orElseThrow();
    }

    private static NodeRule nodeRule(String name, Map<String, Status> statusByNode) {
        return new FakeNodeRule(name, statusByNode, Set.of());
    }

    private static RouteRule routeRule(Set<Route> disrupted) {
        return new FakeRouteRule(disrupted);
    }

    private static FireDetection fire(Instant time) {
        return new FireDetection(new GeoPoint(1, 1), time, Confidence.HIGH);
    }

    private static AirQualityReading reading(Instant time, Kind kind) {
        return new AirQualityReading(new GeoPoint(1, 1), time, 150, kind);
    }

    /** One node rule and one route rule that note the observations they are given and judge nothing. */
    private static final class RecordingRules {

        final List<Observations> byNodeRule = new ArrayList<>();
        final List<Observations> byRouteRule = new ArrayList<>();

        ChainEvaluator evaluator() {
            NodeRule nodeRule = new NodeRule() {
                @Override
                public String name() {
                    return "recording";
                }

                @Override
                public double reachKm() {
                    return 0.0;
                }

                @Override
                public Assessment evaluate(Node node, Observations observations) {
                    byNodeRule.add(observations);
                    return new Assessment(List.of(), List.of());
                }
            };
            RouteRule routeRule = new RouteRule() {
                @Override
                public String name() {
                    return "recording";
                }

                @Override
                public double reachKm() {
                    return 0.0;
                }

                @Override
                public Assessment evaluate(Node from, Node to, Observations observations) {
                    byRouteRule.add(observations);
                    return new Assessment(List.of(), List.of());
                }
            };
            return new ChainEvaluator(new RuleSet(List.of(nodeRule), List.of(routeRule), AGE_LIMITS), AT_PASS);
        }
    }

    /** Gives the named nodes the given status, and reports missing data at the blind ones. */
    private record FakeNodeRule(String name, Map<String, Status> statusByNode, Set<String> blindAt)
            implements NodeRule {

        /** Not used by the evaluator. */
        @Override
        public double reachKm() {
            return 0.0;
        }

        @Override
        public Assessment evaluate(Node node, Observations observations) {
            String id = node.id().toString();
            List<Reason> reasons = statusByNode.containsKey(id)
                    ? List.of(crossed(name, statusByNode.get(id), node.location()))
                    : List.of();
            List<MissingData> missing = blindAt.contains(id)
                    ? List.of(new MissingData(name, "no monitor near " + id))
                    : List.of();
            return new Assessment(reasons, missing);
        }
    }

    /** Disrupts the given routes. */
    private record FakeRouteRule(Set<Route> disrupted) implements RouteRule {

        /** Not used by the evaluator. */
        @Override
        public double reachKm() {
            return 0.0;
        }

        @Override
        public String name() {
            return "route fire";
        }

        @Override
        public Assessment evaluate(Node from, Node to, Observations observations) {
            boolean hit = disrupted.stream()
                    .anyMatch(route -> route.from().equals(from.id()) && route.to().equals(to.id()));
            return hit
                    ? new Assessment(List.of(crossed(name(), Status.DISRUPTED, from.location())), List.of())
                    : new Assessment(List.of(), List.of());
        }
    }

    private static ThresholdCrossed crossed(String rule, Status status, GeoPoint where) {
        return new ThresholdCrossed(rule, status, new FireDetection(where, PASS, Confidence.HIGH), 1.0, 5.0, Unit.KILOMETRES);
    }

    private static NodeId id(String value) {
        return new NodeId(value);
    }

    private static Node node(String id) {
        // Locations do not matter here: the fake rules go by id.
        return new Node(new NodeId(id), id, NodeType.OTHER, new GeoPoint(0, 0));
    }

    private static Route route(String from, String to, double transitHours) {
        return new Route(new NodeId(from), new NodeId(to), transitHours);
    }
}
