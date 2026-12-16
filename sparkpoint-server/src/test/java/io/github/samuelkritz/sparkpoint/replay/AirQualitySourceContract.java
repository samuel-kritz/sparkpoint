package io.github.samuelkritz.sparkpoint.replay;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.source.AirQualitySource;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What every {@link AirQualitySource} must do, whatever it reads from. A test class for an adapter
 * implements this interface and says how to build a source holding given readings; the tests here
 * then run against it.
 *
 * <p>As in {@link FireDataSourceContract}, the source is asked about a smaller box and window inside
 * what it covers, so readings can sit just outside what was asked. Forecast times are the start of a
 * Pacific day (07:00 UTC in summer), as AirNow gives them.
 */
interface AirQualitySourceContract {

    BoundingBox COVERED_AREA = FireDataSourceContract.COVERED_AREA;
    Instant COVERED_FROM = FireDataSourceContract.COVERED_FROM;
    Instant COVERED_TO = FireDataSourceContract.COVERED_TO;

    BoundingBox ASKED_AREA = FireDataSourceContract.ASKED_AREA;
    Instant ASKED_FROM = Instant.parse("2024-07-26T16:00:00Z");
    Instant ASKED_TO = Instant.parse("2024-07-26T19:00:00Z");
    /** When forecasts are asked for: the afternoon of 26 July in California. */
    Instant ASKED_AT = Instant.parse("2024-07-26T19:00:00Z");

    GeoPoint INSIDE = FireDataSourceContract.INSIDE;
    GeoPoint OUTSIDE = new GeoPoint(40.2, -121.75);

    /**
     * A source that can answer for the covered area and time, holding exactly these readings, all of
     * which are inside the covered area (and measured ones inside the covered time).
     */
    AirQualitySource sourceHolding(List<AirQualityReading> readings);

    /** A source that cannot answer about the asked area and time, for whatever reason it has. */
    AirQualitySource sourceThatCannotAnswer();

    private static AirQualityReading measured(GeoPoint place, String time) {
        return new AirQualityReading(place, Instant.parse(time), 120, Kind.OBSERVED);
    }

    private static AirQualityReading forecast(GeoPoint place, String dayStart) {
        return new AirQualityReading(place, Instant.parse(dayStart), 140, Kind.FORECAST);
    }

    @Test
    default void answersTheMeasuredReadingsInsideTheAreaFromTheStartOfTheWindowToItsEndBothIncluded() {
        AirQualityReading justBefore = measured(INSIDE, "2024-07-26T15:00:00Z");
        AirQualityReading atStart = measured(INSIDE, "2024-07-26T16:00:00Z");
        AirQualityReading during = measured(INSIDE, "2024-07-26T17:00:00Z");
        AirQualityReading atEnd = measured(INSIDE, "2024-07-26T19:00:00Z");
        AirQualityReading justAfter = measured(INSIDE, "2024-07-26T20:00:00Z");
        AirQualityReading elsewhere = measured(OUTSIDE, "2024-07-26T17:00:00Z");

        AirQualitySource source = sourceHolding(List.of(justBefore, atStart, elsewhere, during, atEnd, justAfter));

        assertThat(source.measured(ASKED_AREA, ASKED_FROM, ASKED_TO))
                .isEqualTo(new Fetched<>(List.of(atStart, during, atEnd)));
    }

    @Test
    default void neverAnswersAForecastWhenAskedForMeasuredReadings() {
        AirQualityReading today = forecast(INSIDE, "2024-07-26T07:00:00Z");
        AirQualityReading duringWindow = forecast(INSIDE, "2024-07-26T17:00:00Z");

        assertThat(sourceHolding(List.of(today, duringWindow)).measured(ASKED_AREA, ASKED_FROM, ASKED_TO))
                .isEqualTo(new Fetched<AirQualityReading>(List.of()));
    }

    @Test
    default void answersTheForecastsForTheDayThatIncludesTheTimeAndForLaterDays() {
        AirQualityReading yesterday = forecast(INSIDE, "2024-07-25T07:00:00Z");
        AirQualityReading today = forecast(INSIDE, "2024-07-26T07:00:00Z");
        AirQualityReading tomorrow = forecast(INSIDE, "2024-07-27T07:00:00Z");

        assertThat(sourceHolding(List.of(yesterday, today, tomorrow)).forecasts(ASKED_AREA, ASKED_AT))
                .isEqualTo(new Fetched<>(List.of(today, tomorrow)));
    }

    @Test
    default void leavesOutAForecastWhoseDayEndsExactlyAtTheTimeAndKeepsOneStartingThen() {
        // A forecast covers the 24 hours from its time, the end not included.
        AirQualityReading endsNow = forecast(INSIDE, "2024-07-25T19:00:00Z");
        AirQualityReading endsJustAfter = forecast(INSIDE, "2024-07-25T19:00:01Z");
        AirQualityReading startsNow = forecast(INSIDE, "2024-07-26T19:00:00Z");

        assertThat(sourceHolding(List.of(endsNow, endsJustAfter, startsNow)).forecasts(ASKED_AREA, ASKED_AT))
                .isEqualTo(new Fetched<>(List.of(endsJustAfter, startsNow)));
    }

    @Test
    default void answersOnlyForecastsInsideTheAreaAndNeverAMeasuredReading() {
        AirQualityReading elsewhere = forecast(OUTSIDE, "2024-07-26T07:00:00Z");
        AirQualityReading reading = measured(INSIDE, "2024-07-26T18:00:00Z");

        assertThat(sourceHolding(List.of(elsewhere, reading)).forecasts(ASKED_AREA, ASKED_AT))
                .isEqualTo(new Fetched<AirQualityReading>(List.of()));
    }

    @Test
    default void answersUnavailableForBothKindsWhenItCannotAnswer() {
        AirQualitySource source = sourceThatCannotAnswer();

        assertThat(source.measured(ASKED_AREA, ASKED_FROM, ASKED_TO)).isInstanceOf(Unavailable.class);
        assertThat(source.forecasts(ASKED_AREA, ASKED_AT)).isInstanceOf(Unavailable.class);
    }
}
