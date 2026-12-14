package io.github.samuelkritz.sparkpoint.observation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class FireDetectionTest {

    private static final GeoPoint NEAR_CHICO = new GeoPoint(39.85, -121.90);
    private static final Instant PASS = Instant.parse("2024-07-25T09:42:00Z");

    @Test
    void keepsWhereWhenAndHowSure() {
        FireDetection detection = new FireDetection(NEAR_CHICO, PASS, Confidence.HIGH);

        assertThat(detection.location()).isEqualTo(NEAR_CHICO);
        assertThat(detection.time()).isEqualTo(PASS);
        assertThat(detection.confidence()).isEqualTo(Confidence.HIGH);
    }

    @Test
    void isAnObservation() {
        Observation observation = new FireDetection(NEAR_CHICO, PASS, Confidence.LOW);

        assertThat(observation.location()).isEqualTo(NEAR_CHICO);
        assertThat(observation.time()).isEqualTo(PASS);
    }

    @Test
    void confidenceIsOrderedFromLeastToMostSure() {
        assertThat(Confidence.values()).containsExactly(Confidence.LOW, Confidence.NOMINAL, Confidence.HIGH);
    }

    @Test
    void needsEveryField() {
        assertThatNullPointerException()
                .isThrownBy(() -> new FireDetection(null, PASS, Confidence.HIGH))
                .withMessage("location");
        assertThatNullPointerException()
                .isThrownBy(() -> new FireDetection(NEAR_CHICO, null, Confidence.HIGH))
                .withMessage("time");
        assertThatNullPointerException()
                .isThrownBy(() -> new FireDetection(NEAR_CHICO, PASS, null))
                .withMessage("confidence");
    }
}
