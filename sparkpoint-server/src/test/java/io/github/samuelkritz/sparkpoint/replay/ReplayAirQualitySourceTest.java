package io.github.samuelkritz.sparkpoint.replay;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.source.AirQualitySource;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReplayAirQualitySourceTest implements AirQualitySourceContract {

    @Override
    public AirQualitySource sourceHolding(List<AirQualityReading> readings) {
        // The contract's forecasts were all issued before it asks about them.
        return holding(
                readings.stream().filter(reading -> reading.kind() == Kind.OBSERVED).toList(),
                readings.stream()
                        .filter(reading -> reading.kind() == Kind.FORECAST)
                        .map(forecast -> new IssuedForecast(COVERED_FROM, forecast))
                        .toList());
    }

    private static AirQualitySource holding(List<AirQualityReading> measured, List<IssuedForecast> forecasts) {
        return new ReplayAirQualitySource(
                new Recording(COVERED_AREA, COVERED_FROM, COVERED_TO, true, List.of(), measured, forecasts));
    }

    @Override
    public AirQualitySource sourceThatCannotAnswer() {
        // A recording of the right place, but a year earlier.
        Recording lastYear = new Recording(COVERED_AREA, Instant.parse("2023-07-25T00:00:00Z"),
                Instant.parse("2023-07-28T00:00:00Z"), true, List.of(), List.of(), List.of());
        return new ReplayAirQualitySource(lastYear);
    }

    private static final AirQualityReading MEASURED =
            new AirQualityReading(INSIDE, Instant.parse("2024-07-26T18:00:00Z"), 120, Kind.OBSERVED);

    private final AirQualitySource source = sourceHolding(List.of(MEASURED));

    @Test
    void answersForecastsUnavailableWhenTheRecordingHasNoneButStillAnswersMeasuredReadings() {
        AirQualitySource withoutForecasts = new ReplayAirQualitySource(
                new Recording(COVERED_AREA, COVERED_FROM, COVERED_TO, false, List.of(), List.of(MEASURED), List.of()));

        assertThat(withoutForecasts.forecasts(ASKED_AREA, ASKED_AT))
                .isEqualTo(new Unavailable<>("the recording has no air-quality forecasts"));
        assertThat(withoutForecasts.measured(ASKED_AREA, ASKED_FROM, ASKED_TO))
                .isEqualTo(new Fetched<>(List.of(MEASURED)));
    }

    private static IssuedForecast issued(String time, String dayStart, int aqi) {
        return new IssuedForecast(Instant.parse(time),
                new AirQualityReading(INSIDE, Instant.parse(dayStart), aqi, Kind.FORECAST));
    }

    @Test
    void answersWithTheLatestForecastIssuedByTheTimeForEachDayAndNeverALaterOne() {
        // Listed out of order, so the answer cannot come from the order in the recording.
        IssuedForecast revisedToday = issued("2024-07-26T18:00:00Z", "2024-07-26T07:00:00Z", 130);
        IssuedForecast today = issued("2024-07-25T22:00:00Z", "2024-07-26T07:00:00Z", 90);
        IssuedForecast tomorrow = issued("2024-07-25T22:00:00Z", "2024-07-27T07:00:00Z", 95);
        IssuedForecast revisedTomorrow = issued("2024-07-26T22:00:00Z", "2024-07-27T07:00:00Z", 160);
        AirQualitySource source = holding(List.of(), List.of(revisedTomorrow, revisedToday, today, tomorrow));

        assertThat(source.forecasts(ASKED_AREA, Instant.parse("2024-07-25T21:59:59Z")))
                .isEqualTo(new Fetched<AirQualityReading>(List.of()));
        assertThat(source.forecasts(ASKED_AREA, Instant.parse("2024-07-25T22:00:00Z")))
                .isEqualTo(new Fetched<>(List.of(today.forecast(), tomorrow.forecast())));
        assertThat(source.forecasts(ASKED_AREA, Instant.parse("2024-07-26T21:59:59Z")))
                .isEqualTo(new Fetched<>(List.of(revisedToday.forecast(), tomorrow.forecast())));
        assertThat(source.forecasts(ASKED_AREA, Instant.parse("2024-07-26T22:00:00Z")))
                .isEqualTo(new Fetched<>(List.of(revisedTomorrow.forecast(), revisedToday.forecast())));
    }

    @Test
    void isUnavailableWhenTheMeasuredWindowStartsBeforeTheRecording() {
        // DataSources asks for a day of measured readings, so a replay in the recording's first day is
        // missing measured air quality.
        Instant dayBeforeTheFirstHour = Instant.parse("2024-07-24T01:00:00Z");

        assertThat(source.measured(ASKED_AREA, dayBeforeTheFirstHour, Instant.parse("2024-07-25T01:00:00Z")))
                .isEqualTo(new Unavailable<>("the recording covers 2024-07-25T00:00:00Z to 2024-07-28T00:00:00Z,"
                        + " which is not all of the time asked for (2024-07-24T01:00:00Z to 2024-07-25T01:00:00Z)"));
    }

    @Test
    void isUnavailableForBothKindsWhenTheAreaReachesOutsideTheRecording() {
        BoundingBox overTheWestEdge = new BoundingBox(39.5, -123.0, 40.0, -121.5);

        assertThat(source.measured(overTheWestEdge, ASKED_FROM, ASKED_TO)).isInstanceOf(Unavailable.class);
        assertThat(source.forecasts(overTheWestEdge, ASKED_AT)).isInstanceOf(Unavailable.class);
    }

    @Test
    void isUnavailableForForecastsAtATimeOutsideTheRecording() {
        Instant afterTheRecording = Instant.parse("2024-07-28T00:00:01Z");

        assertThat(source.forecasts(ASKED_AREA, afterTheRecording)).isEqualTo(new Unavailable<>(
                "the recording covers 2024-07-25T00:00:00Z to 2024-07-28T00:00:00Z, which is not all of the time"
                        + " asked for (2024-07-28T00:00:01Z to 2024-07-28T00:00:01Z)"));
    }
}
