package io.github.samuelkritz.sparkpoint.rule;

import static io.github.samuelkritz.sparkpoint.rule.Places.ORCHARD;
import static io.github.samuelkritz.sparkpoint.rule.Places.north;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.within;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.geo.GreatCircle;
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

class FireProximityRuleTest {

    private static final Instant PASS = Instant.parse("2024-07-25T09:42:00Z");
    private static final Node NODE = Places.node("orchard", ORCHARD);

    // Watch within 25 km, disrupt within 5 km, ignore low-confidence detections.
    private final FireProximityRule rule = new FireProximityRule(25.0, 5.0, Confidence.NOMINAL);

    @Test
    void isCalledFireProximity() {
        assertThat(rule.name()).isEqualTo("fire proximity");
    }

    @Test
    void isClearWithNoFires() {
        Assessment assessment = rule.evaluate(NODE, fires());

        assertThat(assessment.status()).isEqualTo(Status.CLEAR);
        assertThat(assessment.reasons()).isEmpty();
        assertThat(assessment.isComplete()).isTrue();
    }

    @Test
    void isClearWhenEveryFireIsBeyondTheWatchRadius() {
        assertThat(rule.evaluate(NODE, fires(fireAt(north(ORCHARD, 30.0), Confidence.HIGH))).status())
                .isEqualTo(Status.CLEAR);
    }

    @Test
    void watchesAFireInsideTheWatchRadius() {
        FireDetection fire = fireAt(north(ORCHARD, 18.0), Confidence.HIGH);

        ThresholdCrossed reason = onlyReason(rule.evaluate(NODE, fires(fire)));

        assertThat(reason.rule()).isEqualTo("fire proximity");
        assertThat(reason.status()).isEqualTo(Status.WATCH);
        assertThat(reason.evidence()).isEqualTo(fire);
        assertThat(reason.measured()).isCloseTo(18.0, within(1e-6));
        assertThat(reason.threshold()).isEqualTo(25.0);
        assertThat(reason.unit()).isEqualTo(Unit.KILOMETRES);
    }

    @Test
    void isDisruptedByAFireInsideTheDisruptionRadius() {
        FireDetection fire = fireAt(north(ORCHARD, 3.2), Confidence.HIGH);

        ThresholdCrossed reason = onlyReason(rule.evaluate(NODE, fires(fire)));

        assertThat(reason.status()).isEqualTo(Status.DISRUPTED);
        assertThat(reason.measured()).isCloseTo(3.2, within(1e-6));
        assertThat(reason.threshold()).isEqualTo(5.0);
    }

    @Test
    void citesOnlyTheNearestFireWhateverOrderTheyAreIn() {
        FireDetection far = fireAt(north(ORCHARD, 20.0), Confidence.HIGH);
        FireDetection near = fireAt(north(ORCHARD, 4.0), Confidence.HIGH);
        FireDetection middle = fireAt(north(ORCHARD, 12.0), Confidence.HIGH);

        assertThat(onlyReason(rule.evaluate(NODE, fires(far, near, middle))).evidence()).isEqualTo(near);
        assertThat(onlyReason(rule.evaluate(NODE, fires(near, middle, far))).evidence()).isEqualTo(near);
    }

    @Test
    void ignoresDetectionsBelowTheMinimumConfidence() {
        FireDetection doubtful = fireAt(north(ORCHARD, 1.0), Confidence.LOW);
        FireDetection likely = fireAt(north(ORCHARD, 15.0), Confidence.NOMINAL);

        assertThat(rule.evaluate(NODE, fires(doubtful)).status()).isEqualTo(Status.CLEAR);
        assertThat(onlyReason(rule.evaluate(NODE, fires(doubtful, likely))).evidence()).isEqualTo(likely);
    }

    // A fire exactly on a radius counts as inside it. The radius is set to the distance the geo code
    // (tested on its own) reports, so the comparison is exact.
    @Test
    void aFireExactlyOnARadiusCountsAsInside() {
        GeoPoint edge = north(ORCHARD, 7.0);
        double distance = GreatCircle.distanceKm(ORCHARD, edge);
        FireDetection fire = fireAt(edge, Confidence.HIGH);

        assertThat(new FireProximityRule(25.0, distance, Confidence.LOW).evaluate(NODE, fires(fire)).status())
                .isEqualTo(Status.DISRUPTED);
        assertThat(new FireProximityRule(distance, 1.0, Confidence.LOW).evaluate(NODE, fires(fire)).status())
                .isEqualTo(Status.WATCH);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY})
    void needsPositiveRadii(double radius) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FireProximityRule(radius, 5.0, Confidence.LOW))
                .withMessageContaining("watch radius");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FireProximityRule(25.0, radius, Confidence.LOW))
                .withMessageContaining("disruption radius");
    }

    @Test
    void needsTheWatchRadiusToBeAtLeastTheDisruptionRadius() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FireProximityRule(4.0, 5.0, Confidence.LOW))
                .withMessage("the watch radius (4.0 km) cannot be smaller than the disruption radius (5.0 km)");
    }

    @Test
    void needsAMinimumConfidence() {
        assertThatNullPointerException()
                .isThrownBy(() -> new FireProximityRule(25.0, 5.0, null))
                .withMessage("minimumConfidence");
    }

    private static FireDetection fireAt(GeoPoint location, Confidence confidence) {
        return new FireDetection(location, PASS, confidence);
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
    void looksAsFarAsItsWatchRadius() {
        assertThat(new FireProximityRule(25.0, 5.0, Confidence.NOMINAL).reachKm()).isEqualTo(25.0);
    }

    @Test
    void reportsMissingDataWhenFireDetectionsAreUnavailable() {
        Observations unavailable = new Observations(
                List.of(), List.of(), List.of(), Map.of(ObservationKind.FIRE_DETECTIONS, "FIRMS did not answer"));

        Assessment assessment = rule.evaluate(NODE, unavailable);

        assertThat(assessment.reasons()).isEmpty();
        assertThat(assessment.missingData()).containsExactly(
                new MissingData("fire proximity", "fire detections were unavailable: FIRMS did not answer"));
    }

    @Test
    void isNotTroubledByUnavailableAirQuality() {
        Observations noAir = new Observations(
                List.of(), List.of(), List.of(),
                Map.of(ObservationKind.MEASURED_AIR_QUALITY, "down", ObservationKind.AIR_QUALITY_FORECASTS, "down"));

        assertThat(rule.evaluate(NODE, noAir).isComplete()).isTrue();
    }
}
