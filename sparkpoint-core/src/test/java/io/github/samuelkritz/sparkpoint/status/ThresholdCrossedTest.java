package io.github.samuelkritz.sparkpoint.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class ThresholdCrossedTest {

    private static final FireDetection FIRE =
            new FireDetection(new GeoPoint(39.85, -121.90), Instant.parse("2024-07-25T09:42:00Z"), Confidence.HIGH);

    @Test
    void keepsTheRuleTheEvidenceAndTheNumbers() {
        ThresholdCrossed reason =
                new ThresholdCrossed("fire proximity", Status.DISRUPTED, FIRE, 3.2, 5.0, Unit.KILOMETRES);

        assertThat(reason.rule()).isEqualTo("fire proximity");
        assertThat(reason.status()).isEqualTo(Status.DISRUPTED);
        assertThat(reason.evidence()).isEqualTo(FIRE);
        assertThat(reason.measured()).isEqualTo(3.2);
        assertThat(reason.threshold()).isEqualTo(5.0);
        assertThat(reason.unit()).isEqualTo(Unit.KILOMETRES);
    }

    @Test
    void isAReason() {
        Reason reason = new ThresholdCrossed("fire proximity", Status.WATCH, FIRE, 18.0, 25.0, Unit.KILOMETRES);

        assertThat(reason.status()).isEqualTo(Status.WATCH);
    }

    // Rules on a node produce WATCH or DISRUPTED. CLEAR needs no reason, and DELAYED only comes from
    // an upstream node (docs/PLAN.md section 3).
    @ParameterizedTest
    @EnumSource(value = Status.class, names = {"CLEAR", "DELAYED"})
    void onlyExplainsAWatchOrADisruption(Status status) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ThresholdCrossed("fire proximity", status, FIRE, 3.2, 5.0, Unit.KILOMETRES))
                .withMessage("a crossed threshold means WATCH or DISRUPTED, not " + status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void needsTheRuleToBeNamed(String rule) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ThresholdCrossed(rule, Status.WATCH, FIRE, 3.2, 5.0, Unit.KILOMETRES))
                .withMessage("a reason must name its rule");
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void rejectsAMeasurementThatIsNotARealNumber(double measured) {
        assertThatIllegalArgumentException()
                .isThrownBy(
                        () -> new ThresholdCrossed("fire proximity", Status.WATCH, FIRE, measured, 5.0, Unit.KILOMETRES))
                .withMessageContaining("measured");
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void rejectsAThresholdThatIsNotARealNumber(double threshold) {
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        new ThresholdCrossed("fire proximity", Status.WATCH, FIRE, 3.2, threshold, Unit.KILOMETRES))
                .withMessageContaining("threshold");
    }

    @Test
    void needsEveryField() {
        assertThatNullPointerException()
                .isThrownBy(() -> new ThresholdCrossed(null, Status.WATCH, FIRE, 3.2, 5.0, Unit.KILOMETRES))
                .withMessage("rule");
        assertThatNullPointerException()
                .isThrownBy(() -> new ThresholdCrossed("fire proximity", null, FIRE, 3.2, 5.0, Unit.KILOMETRES))
                .withMessage("status");
        assertThatNullPointerException()
                .isThrownBy(
                        () -> new ThresholdCrossed("fire proximity", Status.WATCH, null, 3.2, 5.0, Unit.KILOMETRES))
                .withMessage("evidence");
        assertThatNullPointerException()
                .isThrownBy(() -> new ThresholdCrossed("fire proximity", Status.WATCH, FIRE, 3.2, 5.0, null))
                .withMessage("unit");
    }
}
