package io.github.samuelkritz.sparkpoint.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AssessmentTest {

    private static final Instant NOON = Instant.parse("2024-07-26T19:00:00Z");
    private static final GeoPoint NEAR_CHICO = new GeoPoint(39.85, -121.90);

    private static final Reason FIRE_WATCH = new ThresholdCrossed(
            "fire proximity",
            Status.WATCH,
            new FireDetection(NEAR_CHICO, NOON, Confidence.NOMINAL),
            18.0,
            25.0,
            Unit.KILOMETRES);
    private static final Reason FIRE_DISRUPTION = new ThresholdCrossed(
            "fire proximity",
            Status.DISRUPTED,
            new FireDetection(NEAR_CHICO, NOON, Confidence.HIGH),
            3.2,
            5.0,
            Unit.KILOMETRES);
    private static final Reason SMOKE_FORECAST = new ThresholdCrossed(
            "air quality forecast",
            Status.WATCH,
            new AirQualityReading(NEAR_CHICO, NOON, 160, AirQualityReading.Kind.FORECAST),
            160,
            150,
            Unit.AQI);
    private static final MissingData NO_MONITOR = new MissingData("air quality", "no air monitor within 50 km");

    @Test
    void isClearWhenNothingWasFound() {
        Assessment assessment = new Assessment(List.of(), List.of());

        assertThat(assessment.status()).isEqualTo(Status.CLEAR);
        assertThat(assessment.reasons()).isEmpty();
        assertThat(assessment.isComplete()).isTrue();
    }

    @Test
    void takesItsStatusFromASingleReason() {
        assertThat(new Assessment(List.of(FIRE_WATCH), List.of()).status()).isEqualTo(Status.WATCH);
        assertThat(new Assessment(List.of(FIRE_DISRUPTION), List.of()).status()).isEqualTo(Status.DISRUPTED);
    }

    @Test
    void takesTheMostSevereStatusWhateverOrderTheReasonsAreIn() {
        assertThat(new Assessment(List.of(FIRE_WATCH, FIRE_DISRUPTION, SMOKE_FORECAST), List.of()).status())
                .isEqualTo(Status.DISRUPTED);
        assertThat(new Assessment(List.of(FIRE_DISRUPTION, SMOKE_FORECAST, FIRE_WATCH), List.of()).status())
                .isEqualTo(Status.DISRUPTED);
    }

    @Test
    void keepsEveryReasonInTheOrderGiven() {
        Assessment assessment = new Assessment(List.of(SMOKE_FORECAST, FIRE_WATCH), List.of());

        assertThat(assessment.reasons()).containsExactly(SMOKE_FORECAST, FIRE_WATCH);
    }

    // The decision of 2026-12-13: missing data never makes a node look worse or better. It is listed
    // beside the status so the dashboard can say "Clear, no air-quality data" instead of "Clear".
    @Test
    void missingDataLeavesTheStatusAloneButMakesTheAssessmentIncomplete() {
        Assessment clearButBlind = new Assessment(List.of(), List.of(NO_MONITOR));

        assertThat(clearButBlind.status()).isEqualTo(Status.CLEAR);
        assertThat(clearButBlind.isComplete()).isFalse();
        assertThat(clearButBlind.missingData()).containsExactly(NO_MONITOR);
    }

    @Test
    void canBeBothAlarmingAndIncomplete() {
        Assessment assessment = new Assessment(List.of(FIRE_DISRUPTION), List.of(NO_MONITOR));

        assertThat(assessment.status()).isEqualTo(Status.DISRUPTED);
        assertThat(assessment.isComplete()).isFalse();
    }

    @Test
    void isNotChangedByLaterChangesToTheListsItWasGiven() {
        List<Reason> reasons = new ArrayList<>(List.of(FIRE_WATCH));
        List<MissingData> missing = new ArrayList<>();
        Assessment assessment = new Assessment(reasons, missing);

        reasons.add(FIRE_DISRUPTION);
        missing.add(NO_MONITOR);

        assertThat(assessment.status()).isEqualTo(Status.WATCH);
        assertThat(assessment.reasons()).containsExactly(FIRE_WATCH);
        assertThat(assessment.isComplete()).isTrue();
    }

    @Test
    void cannotBeChangedThroughItsLists() {
        Assessment assessment = new Assessment(List.of(FIRE_WATCH), List.of());

        assertThatThrownBy(() -> assessment.reasons().add(FIRE_DISRUPTION))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> assessment.missingData().add(NO_MONITOR))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void combinesSeveralByListingTheirReasonsAndMissingDataInOrder() {
        Assessment fire = new Assessment(List.of(FIRE_WATCH), List.of());
        Assessment air = new Assessment(List.of(), List.of(NO_MONITOR));
        Assessment forecast = new Assessment(List.of(SMOKE_FORECAST, FIRE_DISRUPTION), List.of());

        Assessment combined = Assessment.combine(List.of(fire, air, forecast));

        assertThat(combined.reasons()).containsExactly(FIRE_WATCH, SMOKE_FORECAST, FIRE_DISRUPTION);
        assertThat(combined.missingData()).containsExactly(NO_MONITOR);
        assertThat(combined.status()).isEqualTo(Status.DISRUPTED);
    }

    @Test
    void combiningNothingIsClearAndComplete() {
        Assessment combined = Assessment.combine(List.of());

        assertThat(combined.status()).isEqualTo(Status.CLEAR);
        assertThat(combined.isComplete()).isTrue();
    }

    @Test
    void needsBothLists() {
        assertThatNullPointerException().isThrownBy(() -> new Assessment(null, List.of())).withMessage("reasons");
        assertThatNullPointerException()
                .isThrownBy(() -> new Assessment(List.of(), null))
                .withMessage("missingData");
    }
}
