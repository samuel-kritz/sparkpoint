package io.github.samuelkritz.sparkpoint.rule;

import static io.github.samuelkritz.sparkpoint.rule.Places.ORCHARD;
import static io.github.samuelkritz.sparkpoint.rule.Places.north;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.status.Assessment;
import io.github.samuelkritz.sparkpoint.status.MissingData;
import io.github.samuelkritz.sparkpoint.status.Status;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed;
import io.github.samuelkritz.sparkpoint.status.ThresholdCrossed.Unit;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AqiForecastRuleTest {

    private static final Instant TODAY = Instant.parse("2024-07-26T07:00:00Z");
    private static final Instant TOMORROW = Instant.parse("2024-07-27T07:00:00Z");
    private static final Node NODE = Places.node("orchard", ORCHARD);
    private static final GeoPoint NEAR_AREA = north(ORCHARD, 10.0);
    private static final GeoPoint FAR_AREA = north(ORCHARD, 40.0);

    // Watch when the forecast reaches AQI 151, for forecast areas up to 80 km away.
    private final AqiForecastRule rule = new AqiForecastRule(151, 80.0);

    @Test
    void isCalledAirQualityForecast() {
        assertThat(rule.name()).isEqualTo("air quality forecast");
    }

    // A forecast only ever raises WATCH, however bad it is.
    @ParameterizedTest
    @CsvSource({
        "150, CLEAR",
        "151, WATCH",
        "400, WATCH",
    })
    void watchesAForecastAtOrAboveTheLevel(int aqi, Status expected) {
        Assessment assessment = rule.evaluate(NODE, readings(forecast(NEAR_AREA, TODAY, aqi)));

        assertThat(assessment.status()).isEqualTo(expected);
        assertThat(assessment.isComplete()).isTrue();
    }

    @Test
    void explainsAWatchWithTheForecastAndTheLevel() {
        AirQualityReading smoky = forecast(NEAR_AREA, TOMORROW, 170);

        ThresholdCrossed reason = onlyReason(rule.evaluate(NODE, readings(smoky)));

        assertThat(reason.rule()).isEqualTo("air quality forecast");
        assertThat(reason.status()).isEqualTo(Status.WATCH);
        assertThat(reason.evidence()).isEqualTo(smoky);
        assertThat(reason.measured()).isEqualTo(170.0);
        assertThat(reason.threshold()).isEqualTo(151.0);
        assertThat(reason.unit()).isEqualTo(Unit.AQI);
    }

    @Test
    void theNearestForecastAreaDecides() {
        AirQualityReading clean = forecast(NEAR_AREA, TODAY, 60);
        AirQualityReading smoky = forecast(FAR_AREA, TODAY, 220);

        assertThat(rule.evaluate(NODE, readings(smoky, clean)).status()).isEqualTo(Status.CLEAR);
    }

    // AirNow forecasts today and the next few days. Any of them reaching the level is worth watching.
    @Test
    void usesTheWorstDayForecastForTheNearestArea() {
        AirQualityReading today = forecast(NEAR_AREA, TODAY, 90);
        AirQualityReading tomorrow = forecast(NEAR_AREA, TOMORROW, 180);

        assertThat(onlyReason(rule.evaluate(NODE, readings(today, tomorrow))).evidence()).isEqualTo(tomorrow);
        assertThat(onlyReason(rule.evaluate(NODE, readings(tomorrow, today))).evidence()).isEqualTo(tomorrow);
    }

    @Test
    void reportsMissingDataWhenNoForecastAreaIsInRange() {
        Assessment assessment = rule.evaluate(NODE, readings(forecast(north(ORCHARD, 90.0), TODAY, 300)));

        assertThat(assessment.status()).isEqualTo(Status.CLEAR);
        assertThat(assessment.missingData())
                .containsExactly(new MissingData("air quality forecast", "no air-quality forecast within 80 km"));
    }

    @Test
    void ignoresMeasuredReadings() {
        Assessment assessment =
                rule.evaluate(NODE, readings(new AirQualityReading(NEAR_AREA, TODAY, 300, Kind.OBSERVED)));

        assertThat(assessment.status()).isEqualTo(Status.CLEAR);
        assertThat(assessment.isComplete()).isFalse();
    }

    @Test
    void needsALevelFromZeroUp() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AqiForecastRule(-1, 80.0))
                .withMessage("an AQI level cannot be negative, but the watch level was -1");
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY})
    void needsAPositiveForecastRange(double range) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AqiForecastRule(151, range))
                .withMessageContaining("forecast range");
    }

    private static AirQualityReading forecast(GeoPoint location, Instant time, int aqi) {
        return new AirQualityReading(location, time, aqi, Kind.FORECAST);
    }

    private static Observations readings(AirQualityReading... readings) {
        return new Observations(List.of(), List.of(readings));
    }

    private static ThresholdCrossed onlyReason(Assessment assessment) {
        assertThat(assessment.isComplete()).isTrue();
        assertThat(assessment.reasons()).hasSize(1);
        return (ThresholdCrossed) assessment.reasons().getFirst();
    }

    @Test
    void looksAsFarAsItsForecastRange() {
        assertThat(new AqiForecastRule(101, 100.0).reachKm()).isEqualTo(100.0);
    }

    @Test
    void reportsMissingDataWhenForecastsAreUnavailable() {
        Observations unavailable = new Observations(
                List.of(), List.of(), List.of(),
                Map.of(ObservationKind.AIR_QUALITY_FORECASTS, "the recording has no forecasts"));

        Assessment assessment = rule.evaluate(NODE, unavailable);

        assertThat(assessment.reasons()).isEmpty();
        assertThat(assessment.missingData()).containsExactly(new MissingData(
                "air quality forecast", "air-quality forecasts were unavailable: the recording has no forecasts"));
    }

    @Test
    void stillJudgesForecastsWhenOnlyMeasuredAirQualityIsUnavailable() {
        Observations forecastsOnly = new Observations(
                List.of(), List.of(forecast(NEAR_AREA, TODAY, 160)), List.of(),
                Map.of(ObservationKind.MEASURED_AIR_QUALITY, "AirNow did not answer"));

        Assessment assessment = rule.evaluate(NODE, forecastsOnly);

        assertThat(assessment.status()).isEqualTo(Status.WATCH);
        assertThat(assessment.isComplete()).isTrue();
    }
}
