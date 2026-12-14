package io.github.samuelkritz.sparkpoint.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ObservationsTest {

    private static final Instant NOW = Instant.parse("2024-07-26T19:00:00Z");
    private static final FireDetection FIRE = new FireDetection(Places.ORCHARD, NOW, Confidence.HIGH);
    private static final AirQualityReading READING =
            new AirQualityReading(Places.ORCHARD, NOW, 80, AirQualityReading.Kind.OBSERVED);

    @Test
    void keepsBothKindsOfObservation() {
        Observations observations = new Observations(List.of(FIRE), List.of(READING));

        assertThat(observations.fireDetections()).containsExactly(FIRE);
        assertThat(observations.airQualityReadings()).containsExactly(READING);
    }

    @Test
    void isNotChangedByLaterChangesToTheListsItWasGiven() {
        List<FireDetection> fires = new ArrayList<>();
        List<AirQualityReading> readings = new ArrayList<>();
        Observations observations = new Observations(fires, readings);

        fires.add(FIRE);
        readings.add(READING);

        assertThat(observations.fireDetections()).isEmpty();
        assertThat(observations.airQualityReadings()).isEmpty();
    }

    @Test
    void needsBothLists() {
        assertThatNullPointerException()
                .isThrownBy(() -> new Observations(null, List.of()))
                .withMessage("fireDetections");
        assertThatNullPointerException()
                .isThrownBy(() -> new Observations(List.of(), null))
                .withMessage("airQualityReadings");
    }
}
