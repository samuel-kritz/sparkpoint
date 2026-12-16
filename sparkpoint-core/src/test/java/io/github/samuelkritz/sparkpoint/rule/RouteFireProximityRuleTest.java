package io.github.samuelkritz.sparkpoint.rule;

import static io.github.samuelkritz.sparkpoint.rule.Places.KM_PER_DEGREE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.within;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import io.github.samuelkritz.sparkpoint.status.MissingData;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// The route runs along the equator from 0°E to 2°E, so distances are easy to work out by hand: a
// fire due north of the route is (latitude × km per degree) from it, and a fire on the equator past
// the end is (longitude beyond 2° × km per degree) from the end.
class RouteFireProximityRuleTest {

    private static final Instant PASS = Instant.parse("2024-07-25T09:42:00Z");
    private static final Node FROM = Places.node("west", new GeoPoint(0.0, 0.0));
    private static final Node TO = Places.node("east", new GeoPoint(0.0, 2.0));

    // Disrupt the route for a fire within 10 km of it, ignoring low-confidence detections.
    private final RouteFireProximityRule rule = new RouteFireProximityRule(10.0, Confidence.NOMINAL);

    @Test
    void isCalledRouteFireProximity() {
        assertThat(rule.name()).isEqualTo("route fire proximity");
    }

    @Test
    void isClearWithNoFires() {
        Assessment assessment = rule.evaluate(FROM, TO, fires());

        assertThat(assessment.status()).isEqualTo(Status.CLEAR);
        assertThat(assessment.isComplete()).isTrue();
    }

    @Test
    void isDisruptedByAFireBesideTheRouteInsideTheCorridor() {
        FireDetection fire = fireKmNorthOfTheMiddle(6.0, Confidence.HIGH);

        ThresholdCrossed reason = onlyReason(rule.evaluate(FROM, TO, fires(fire)));

        assertThat(reason.rule()).isEqualTo("route fire proximity");
        assertThat(reason.status()).isEqualTo(Status.DISRUPTED);
        assertThat(reason.evidence()).isEqualTo(fire);
        assertThat(reason.measured()).isCloseTo(6.0, within(1e-6));
        assertThat(reason.threshold()).isEqualTo(10.0);
        assertThat(reason.unit()).isEqualTo(Unit.KILOMETRES);
    }

    @Test
    void isClearWhenTheFireIsBesideTheRouteButOutsideTheCorridor() {
        assertThat(rule.evaluate(FROM, TO, fires(fireKmNorthOfTheMiddle(14.0, Confidence.HIGH))).status())
                .isEqualTo(Status.CLEAR);
    }

    @Test
    void measuresAFirePastTheEndFromTheEnd() {
        FireDetection fire = new FireDetection(new GeoPoint(0.0, 2.0 + 4.0 / KM_PER_DEGREE), PASS, Confidence.HIGH);

        assertThat(onlyReason(rule.evaluate(FROM, TO, fires(fire))).measured()).isCloseTo(4.0, within(1e-6));
    }

    @Test
    void citesOnlyTheNearestFire() {
        FireDetection farther = fireKmNorthOfTheMiddle(8.0, Confidence.HIGH);
        FireDetection nearer = fireKmNorthOfTheMiddle(2.0, Confidence.HIGH);

        assertThat(onlyReason(rule.evaluate(FROM, TO, fires(farther, nearer))).evidence()).isEqualTo(nearer);
        assertThat(onlyReason(rule.evaluate(FROM, TO, fires(nearer, farther))).evidence()).isEqualTo(nearer);
    }

    @Test
    void ignoresDetectionsBelowTheMinimumConfidence() {
        FireDetection doubtful = fireKmNorthOfTheMiddle(1.0, Confidence.LOW);

        assertThat(rule.evaluate(FROM, TO, fires(doubtful)).status()).isEqualTo(Status.CLEAR);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY})
    void needsAPositiveCorridor(double corridor) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new RouteFireProximityRule(corridor, Confidence.LOW))
                .withMessageContaining("corridor");
    }

    @Test
    void needsAMinimumConfidence() {
        assertThatNullPointerException()
                .isThrownBy(() -> new RouteFireProximityRule(10.0, null))
                .withMessage("minimumConfidence");
    }

    private static FireDetection fireKmNorthOfTheMiddle(double km, Confidence confidence) {
        return new FireDetection(new GeoPoint(km / KM_PER_DEGREE, 1.0), PASS, confidence);
    }

    private static Observations fires(FireDetection... detections) {
        return new Observations(List.of(detections), List.of());
    }

    private static ThresholdCrossed onlyReason(Assessment assessment) {
        assertThat(assessment.isComplete()).isTrue();
        assertThat(assessment.reasons()).hasSize(1);
        return (ThresholdCrossed) assessment.reasons().getFirst();
    }

    @Test
    void looksAsFarAsItsCorridor() {
        assertThat(new RouteFireProximityRule(5.0, Confidence.NOMINAL).reachKm()).isEqualTo(5.0);
    }

    @Test
    void reportsMissingDataWhenFireDetectionsAreUnavailable() {
        Observations unavailable = new Observations(
                List.of(), List.of(), List.of(), Map.of(ObservationKind.FIRE_DETECTIONS, "FIRMS did not answer"));

        Assessment assessment = rule.evaluate(FROM, TO, unavailable);

        assertThat(assessment.reasons()).isEmpty();
        assertThat(assessment.missingData()).containsExactly(
                new MissingData("route fire proximity", "fire detections were unavailable: FIRMS did not answer"));
    }
}
