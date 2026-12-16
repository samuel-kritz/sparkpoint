package io.github.samuelkritz.sparkpoint.rule;

import static io.github.samuelkritz.sparkpoint.rule.Places.ORCHARD;
import static io.github.samuelkritz.sparkpoint.rule.Places.north;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.github.samuelkritz.sparkpoint.chain.Node;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.geo.GreatCircle;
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

class AqiThresholdRuleTest {

    private static final Instant HOUR = Instant.parse("2024-07-26T19:00:00Z");
    private static final Node NODE = Places.node("orchard", ORCHARD);
    private static final GeoPoint NEAR_MONITOR = north(ORCHARD, 8.0);
    private static final GeoPoint FAR_MONITOR = north(ORCHARD, 35.0);

    // Watch at AQI 101 ("unhealthy for sensitive groups"), disrupt at 201 ("very unhealthy"),
    // trust monitors up to 50 km away.
    private final AqiThresholdRule rule = new AqiThresholdRule(101, 201, 50.0);

    @Test
    void isCalledAirQuality() {
        assertThat(rule.name()).isEqualTo("air quality");
    }

    @ParameterizedTest
    @CsvSource({
        "0, CLEAR",
        "100, CLEAR",
        "101, WATCH",
        "200, WATCH",
        "201, DISRUPTED",
        "640, DISRUPTED",
    })
    void comparesTheReadingWithBothLevels(int aqi, Status expected) {
        Assessment assessment = rule.evaluate(NODE, readings(observed(NEAR_MONITOR, HOUR, aqi)));

        assertThat(assessment.status()).isEqualTo(expected);
        assertThat(assessment.isComplete()).isTrue();
    }

    @Test
    void explainsAWatchWithTheReadingAndTheLevel() {
        AirQualityReading reading = observed(NEAR_MONITOR, HOUR, 150);

        ThresholdCrossed reason = onlyReason(rule.evaluate(NODE, readings(reading)));

        assertThat(reason.rule()).isEqualTo("air quality");
        assertThat(reason.status()).isEqualTo(Status.WATCH);
        assertThat(reason.evidence()).isEqualTo(reading);
        assertThat(reason.measured()).isEqualTo(150.0);
        assertThat(reason.threshold()).isEqualTo(101.0);
        assertThat(reason.unit()).isEqualTo(Unit.AQI);
    }

    @Test
    void explainsADisruptionWithTheDisruptionLevel() {
        ThresholdCrossed reason = onlyReason(rule.evaluate(NODE, readings(observed(NEAR_MONITOR, HOUR, 250))));

        assertThat(reason.status()).isEqualTo(Status.DISRUPTED);
        assertThat(reason.threshold()).isEqualTo(201.0);
    }

    // Sam's decision of 2026-12-13: the nearest monitor speaks for the node, even if a farther one
    // in range reads worse.
    @Test
    void theNearestMonitorDecidesWhateverOrderTheReadingsAreIn() {
        AirQualityReading clean = observed(NEAR_MONITOR, HOUR, 40);
        AirQualityReading smoky = observed(FAR_MONITOR, HOUR, 300);

        assertThat(rule.evaluate(NODE, readings(smoky, clean)).status()).isEqualTo(Status.CLEAR);
        assertThat(rule.evaluate(NODE, readings(clean, smoky)).status()).isEqualTo(Status.CLEAR);
    }

    @Test
    void usesTheLatestReadingFromTheNearestMonitor() {
        AirQualityReading earlier = observed(NEAR_MONITOR, HOUR.minusSeconds(3600), 250);
        AirQualityReading latest = observed(NEAR_MONITOR, HOUR, 120);

        assertThat(onlyReason(rule.evaluate(NODE, readings(latest, earlier))).evidence()).isEqualTo(latest);
        assertThat(onlyReason(rule.evaluate(NODE, readings(earlier, latest))).evidence()).isEqualTo(latest);
    }

    @Test
    void reportsMissingDataWhenNoMonitorIsInRange() {
        Assessment assessment = rule.evaluate(NODE, readings(observed(north(ORCHARD, 60.0), HOUR, 300)));

        assertThat(assessment.status()).isEqualTo(Status.CLEAR);
        assertThat(assessment.missingData())
                .containsExactly(new MissingData("air quality", "no air monitor within 50 km"));
    }

    @Test
    void ignoresForecasts() {
        Assessment assessment = rule.evaluate(
                NODE, readings(new AirQualityReading(NEAR_MONITOR, HOUR, 300, Kind.FORECAST)));

        assertThat(assessment.status()).isEqualTo(Status.CLEAR);
        assertThat(assessment.isComplete()).isFalse();
    }

    @Test
    void aMonitorExactlyAtTheRangeLimitCounts() {
        GeoPoint edge = north(ORCHARD, 12.0);
        AqiThresholdRule edgeRule = new AqiThresholdRule(101, 201, GreatCircle.distanceKm(ORCHARD, edge));

        assertThat(edgeRule.evaluate(NODE, readings(observed(edge, HOUR, 150))).status())
                .isEqualTo(Status.WATCH);
    }

    @Test
    void needsLevelsFromZeroUpWithWatchNoHigherThanDisruption() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AqiThresholdRule(-1, 201, 50.0))
                .withMessage("an AQI level cannot be negative, but the watch level was -1");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AqiThresholdRule(202, 201, 50.0))
                .withMessage("the watch level (AQI 202) cannot be above the disruption level (AQI 201)");
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY})
    void needsAPositiveMonitorRange(double range) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AqiThresholdRule(101, 201, range))
                .withMessageContaining("monitor range");
    }

    private static AirQualityReading observed(GeoPoint location, Instant time, int aqi) {
        return new AirQualityReading(location, time, aqi, Kind.OBSERVED);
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
    void looksAsFarAsItsMonitorRange() {
        assertThat(new AqiThresholdRule(101, 201, 50.0).reachKm()).isEqualTo(50.0);
    }

    @Test
    void reportsMissingDataWhenMeasuredAirQualityIsUnavailable() {
        Observations unavailable = new Observations(
                List.of(), List.of(), List.of(), Map.of(ObservationKind.MEASURED_AIR_QUALITY, "AirNow did not answer"));

        Assessment assessment = rule.evaluate(NODE, unavailable);

        assertThat(assessment.reasons()).isEmpty();
        assertThat(assessment.missingData()).containsExactly(
                new MissingData("air quality", "measured air quality was unavailable: AirNow did not answer"));
    }

    @Test
    void stillJudgesMeasuredReadingsWhenOnlyForecastsAreUnavailable() {
        Observations measuredOnly = new Observations(
                List.of(), List.of(observed(NEAR_MONITOR, HOUR, 150)), List.of(),
                Map.of(ObservationKind.AIR_QUALITY_FORECASTS, "the recording has no forecasts"));

        assertThat(onlyReason(rule.evaluate(NODE, measuredOnly)).status()).isEqualTo(Status.WATCH);
    }

    // The known limit left by the age limits (PR #30): a monitor whose readings are all too old used to
    // be reported as no monitor at all.
    @Test
    void namesTheNearbyMonitorWhoseReadingsAreAllOutdated() {
        AirQualityReading olderStill = observed(NEAR_MONITOR, Instant.parse("2024-07-26T13:00:00Z"), 90);
        AirQualityReading lastReport = observed(NEAR_MONITOR, Instant.parse("2024-07-26T14:00:00Z"), 90);

        Assessment assessment = rule.evaluate(NODE, outdated(lastReport, olderStill));

        assertThat(assessment.reasons()).isEmpty();
        assertThat(assessment.missingData()).containsExactly(new MissingData(
                "air quality",
                "the nearest air monitor, 8 km away, last reported at 2024-07-26T14:00:00Z,"
                        + " which is older than the age limit"));
    }

    @Test
    void namesTheNearestOutdatedMonitor() {
        AirQualityReading far = observed(FAR_MONITOR, Instant.parse("2024-07-26T15:00:00Z"), 90);
        AirQualityReading near = observed(NEAR_MONITOR, Instant.parse("2024-07-26T14:00:00Z"), 90);

        assertThat(rule.evaluate(NODE, outdated(far, near)).missingData().getFirst().what())
                .startsWith("the nearest air monitor, 8 km away,");
    }

    @Test
    void saysThereIsNoMonitorWhenTheOutdatedOnesAreOutOfRange() {
        AirQualityReading tooFar = observed(north(ORCHARD, 60.0), Instant.parse("2024-07-26T14:00:00Z"), 90);

        assertThat(rule.evaluate(NODE, outdated(tooFar)).missingData())
                .containsExactly(new MissingData("air quality", "no air monitor within 50 km"));
    }

    @Test
    void aCurrentReadingInRangeWinsOverANearerOutdatedMonitor() {
        AirQualityReading current = observed(FAR_MONITOR, HOUR, 150);
        AirQualityReading outdated = observed(NEAR_MONITOR, Instant.parse("2024-07-26T14:00:00Z"), 40);

        Observations observations = new Observations(List.of(), List.of(current), List.of(outdated), Map.of());

        assertThat(onlyReason(rule.evaluate(NODE, observations)).evidence()).isEqualTo(current);
    }

    private static Observations outdated(AirQualityReading... readings) {
        return new Observations(List.of(), List.of(), List.of(readings), Map.of());
    }
}
