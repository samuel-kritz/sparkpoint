package io.github.samuelkritz.sparkpoint.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// Times are written out in full so each age can be checked by eye against the limits: 24 hours for
// fire detections and 3 hours for air-quality readings, the recommended values.
class ObservationAgeLimitsTest {

    private static final ObservationAgeLimits RECOMMENDED = new ObservationAgeLimits(24, 3);

    private static final Instant NOW = Instant.parse("2024-07-26T19:00:00Z");

    @Nested
    class FireDetections {

        @Test
        void countExactlyAtTheLimit() {
            FireDetection dayOld = fireAt("2024-07-25T19:00:00Z");

            assertThat(firesKept(dayOld)).containsExactly(dayOld);
        }

        @Test
        void areIgnoredOnceOlderThanTheLimit() {
            FireDetection justTooOld = fireAt("2024-07-25T18:59:59Z");

            assertThat(firesKept(justTooOld)).isEmpty();
        }

        @Test
        void countWhenFresh() {
            FireDetection thisPass = fireAt("2024-07-26T19:00:00Z");
            FireDetection lastNight = fireAt("2024-07-26T09:42:00Z");

            assertThat(firesKept(thisPass, lastNight)).containsExactly(thisPass, lastNight);
        }

        private List<FireDetection> firesKept(FireDetection... fires) {
            return RECOMMENDED.currentAt(NOW, new Observations(List.of(fires), List.of())).fireDetections();
        }
    }

    @Nested
    class MeasuredAirQuality {

        @Test
        void countsExactlyAtTheLimit() {
            AirQualityReading threeHoursOld = readingAt("2024-07-26T16:00:00Z", Kind.OBSERVED);

            assertThat(readingsKept(threeHoursOld)).containsExactly(threeHoursOld);
        }

        @Test
        void isIgnoredOnceOlderThanTheLimit() {
            AirQualityReading justTooOld = readingAt("2024-07-26T15:59:59Z", Kind.OBSERVED);

            assertThat(readingsKept(justTooOld)).isEmpty();
        }

        @Test
        void hasItsOwnLimitApartFromFireDetections() {
            // Five hours old: within the fire limit, outside the air-quality limit.
            FireDetection fire = fireAt("2024-07-26T14:00:00Z");
            AirQualityReading reading = readingAt("2024-07-26T14:00:00Z", Kind.OBSERVED);

            Observations kept = RECOMMENDED.currentAt(NOW, new Observations(List.of(fire), List.of(reading)));

            assertThat(kept.fireDetections()).containsExactly(fire);
            assertThat(kept.airQualityReadings()).isEmpty();
        }
    }

    @Nested
    class Forecasts {

        // A forecast's time is the start of the day it forecasts; here, midnight Pacific Daylight Time.
        private static final String TODAY = "2024-07-26T07:00:00Z";

        @Test
        void countUntilTheLastMomentOfTheirDay() {
            AirQualityReading today = readingAt(TODAY, Kind.FORECAST);

            assertThat(readingsKeptAt("2024-07-27T06:59:59Z", today)).containsExactly(today);
        }

        @Test
        void areIgnoredOnceTheirDayHasEnded() {
            AirQualityReading today = readingAt(TODAY, Kind.FORECAST);

            assertThat(readingsKeptAt("2024-07-27T07:00:00Z", today)).isEmpty();
        }

        @Test
        void doNotUseTheAirQualityAgeLimit() {
            // Twelve hours after the day began: far past 3 hours, but the day is not over.
            AirQualityReading today = readingAt(TODAY, Kind.FORECAST);

            assertThat(readingsKeptAt("2024-07-26T19:00:00Z", today)).containsExactly(today);
        }

        @Test
        void countForDaysStillToCome() {
            AirQualityReading tomorrow = readingAt("2024-07-27T07:00:00Z", Kind.FORECAST);

            assertThat(readingsKeptAt("2024-07-26T19:00:00Z", tomorrow)).containsExactly(tomorrow);
        }

        private List<AirQualityReading> readingsKeptAt(String now, AirQualityReading... readings) {
            return RECOMMENDED
                    .currentAt(Instant.parse(now), new Observations(List.of(), List.of(readings)))
                    .airQualityReadings();
        }
    }

    @Test
    void keepsTheMeasuredReadingsItIgnoresAsOutdated() {
        // So a rule can say a monitor is there but has not reported lately, rather than that there is none.
        AirQualityReading tooOld = readingAt("2024-07-26T14:00:00Z", Kind.OBSERVED);
        AirQualityReading current = readingAt("2024-07-26T18:00:00Z", Kind.OBSERVED);

        Observations kept = RECOMMENDED.currentAt(NOW, new Observations(List.of(), List.of(tooOld, current)));

        assertThat(kept.airQualityReadings()).containsExactly(current);
        assertThat(kept.outdatedAirQualityReadings()).containsExactly(tooOld);
    }

    @Test
    void doesNotKeepEndedForecastsOrOldFiresAsOutdated() {
        AirQualityReading yesterday = readingAt("2024-07-25T07:00:00Z", Kind.FORECAST);

        Observations kept = RECOMMENDED.currentAt(
                NOW, new Observations(List.of(fireAt("2024-07-24T19:00:00Z")), List.of(yesterday)));

        assertThat(kept.fireDetections()).isEmpty();
        assertThat(kept.airQualityReadings()).isEmpty();
        assertThat(kept.outdatedAirQualityReadings()).isEmpty();
    }

    @Test
    void keepsReadingsThatWereAlreadyOutdated() {
        AirQualityReading alreadyOutdated = readingAt("2024-07-26T10:00:00Z", Kind.OBSERVED);
        AirQualityReading tooOld = readingAt("2024-07-26T14:00:00Z", Kind.OBSERVED);

        Observations kept = RECOMMENDED.currentAt(
                NOW, new Observations(List.of(), List.of(tooOld), List.of(alreadyOutdated), Map.of()));

        assertThat(kept.outdatedAirQualityReadings()).containsExactly(alreadyOutdated, tooOld);
    }

    @Test
    void keepsWhichKindsWereUnavailable() {
        Map<ObservationKind, String> unavailable = Map.of(
                ObservationKind.FIRE_DETECTIONS, "FIRMS did not answer",
                ObservationKind.AIR_QUALITY_FORECASTS, "the recording has no forecasts");

        Observations kept = RECOMMENDED.currentAt(
                NOW, new Observations(List.of(), List.of(), List.of(), unavailable));

        assertThat(kept.unavailable()).isEqualTo(unavailable);
    }

    @Test
    void keepsTheOrderOfWhatItKeeps() {
        AirQualityReading forecast = readingAt("2024-07-26T07:00:00Z", Kind.FORECAST);
        AirQualityReading tooOld = readingAt("2024-07-26T10:00:00Z", Kind.OBSERVED);
        AirQualityReading measured = readingAt("2024-07-26T18:00:00Z", Kind.OBSERVED);

        assertThat(readingsKept(forecast, tooOld, measured)).containsExactly(forecast, measured);
    }

    @Test
    void rejectsLimitsBelowOneHour() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ObservationAgeLimits(0, 3))
                .withMessage("the fire detection age limit must be at least 1 hour, but was 0");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ObservationAgeLimits(24, -3))
                .withMessage("the air-quality age limit must be at least 1 hour, but was -3");
    }

    @Test
    void acceptsOneHour() {
        ObservationAgeLimits shortest = new ObservationAgeLimits(1, 1);

        assertThat(shortest.fireDetectionMaxAgeHours()).isEqualTo(1);
        assertThat(shortest.airQualityMaxAgeHours()).isEqualTo(1);
    }

    @Test
    void needsATimeAndObservations() {
        Observations none = new Observations(List.of(), List.of());

        assertThatNullPointerException().isThrownBy(() -> RECOMMENDED.currentAt(null, none));
        assertThatNullPointerException().isThrownBy(() -> RECOMMENDED.currentAt(NOW, null));
    }

    // --- helpers ---

    private static List<AirQualityReading> readingsKept(AirQualityReading... readings) {
        return RECOMMENDED.currentAt(NOW, new Observations(List.of(), List.of(readings))).airQualityReadings();
    }

    private static FireDetection fireAt(String time) {
        return new FireDetection(Places.ORCHARD, Instant.parse(time), Confidence.HIGH);
    }

    private static AirQualityReading readingAt(String time, Kind kind) {
        return new AirQualityReading(Places.ORCHARD, Instant.parse(time), 150, kind);
    }
}
