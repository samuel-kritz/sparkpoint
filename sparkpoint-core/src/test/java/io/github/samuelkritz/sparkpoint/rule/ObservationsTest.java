package io.github.samuelkritz.sparkpoint.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ObservationsTest {

    private static final Instant NOW = Instant.parse("2024-07-26T19:00:00Z");
    private static final FireDetection FIRE = new FireDetection(Places.ORCHARD, NOW, Confidence.HIGH);
    private static final AirQualityReading READING =
            new AirQualityReading(Places.ORCHARD, NOW, 80, AirQualityReading.Kind.OBSERVED);
    private static final AirQualityReading FORECAST =
            new AirQualityReading(Places.ORCHARD, NOW, 80, AirQualityReading.Kind.FORECAST);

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

    @Test
    void withJustTheListsHasEverythingAvailableAndNothingOutdated() {
        Observations observations = new Observations(List.of(FIRE), List.of(READING));

        assertThat(observations.outdatedAirQualityReadings()).isEmpty();
        assertThat(observations.unavailable()).isEmpty();
        for (ObservationKind kind : ObservationKind.values()) {
            assertThat(observations.whyUnavailable(kind)).as(kind.toString()).isEmpty();
        }
    }

    @Test
    void saysWhichKindsWereUnavailableAndWhy() {
        Observations observations = new Observations(
                List.of(), List.of(FORECAST), List.of(),
                Map.of(ObservationKind.FIRE_DETECTIONS, "FIRMS did not answer",
                        ObservationKind.MEASURED_AIR_QUALITY, "AirNow refused the key"));

        assertThat(observations.whyUnavailable(ObservationKind.FIRE_DETECTIONS)).contains("FIRMS did not answer");
        assertThat(observations.whyUnavailable(ObservationKind.MEASURED_AIR_QUALITY))
                .contains("AirNow refused the key");
        assertThat(observations.whyUnavailable(ObservationKind.AIR_QUALITY_FORECASTS)).isEmpty();
    }

    @Test
    void refusesObservationsOfAKindItSaysWasUnavailable() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Observations(
                        List.of(FIRE), List.of(), List.of(), Map.of(ObservationKind.FIRE_DETECTIONS, "down")))
                .withMessage("fire detections were unavailable, so there cannot be any");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Observations(
                        List.of(), List.of(READING), List.of(), Map.of(ObservationKind.MEASURED_AIR_QUALITY, "down")))
                .withMessage("measured air quality was unavailable, so there cannot be any");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Observations(
                        List.of(), List.of(), List.of(READING), Map.of(ObservationKind.MEASURED_AIR_QUALITY, "down")))
                .withMessage("measured air quality was unavailable, so there cannot be any");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Observations(
                        List.of(), List.of(FORECAST), List.of(), Map.of(ObservationKind.AIR_QUALITY_FORECASTS, "down")))
                .withMessage("air-quality forecasts were unavailable, so there cannot be any");
    }

    @Test
    void allowsForecastsWhenOnlyMeasuredAirQualityWasUnavailable() {
        Observations observations = new Observations(
                List.of(), List.of(FORECAST), List.of(), Map.of(ObservationKind.MEASURED_AIR_QUALITY, "down"));

        assertThat(observations.airQualityReadings()).containsExactly(FORECAST);
    }

    @Test
    void needsAReasonForEachUnavailableKind() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Observations(
                        List.of(), List.of(), List.of(), Map.of(ObservationKind.FIRE_DETECTIONS, " ")))
                .withMessage("an unavailable kind needs a reason, but fire detections had none");
    }

    @Test
    void keepsOnlyMeasuredReadingsAsOutdated() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Observations(List.of(), List.of(), List.of(FORECAST), Map.of()))
                .withMessage("only measured readings are kept as outdated, but a forecast was given");
    }

    @Test
    void isNotChangedByLaterChangesToTheOutdatedListOrTheReasons() {
        List<AirQualityReading> outdated = new ArrayList<>();
        Map<ObservationKind, String> unavailable = new EnumMap<>(ObservationKind.class);
        Observations observations = new Observations(List.of(), List.of(), outdated, unavailable);

        outdated.add(READING);
        unavailable.put(ObservationKind.FIRE_DETECTIONS, "down");

        assertThat(observations.outdatedAirQualityReadings()).isEmpty();
        assertThat(observations.unavailable()).isEmpty();
    }

    @Test
    void needsTheOutdatedListAndTheReasons() {
        assertThatNullPointerException()
                .isThrownBy(() -> new Observations(List.of(), List.of(), null, Map.of()))
                .withMessage("outdatedAirQualityReadings");
        assertThatNullPointerException()
                .isThrownBy(() -> new Observations(List.of(), List.of(), List.of(), null))
                .withMessage("unavailable");
    }
}
