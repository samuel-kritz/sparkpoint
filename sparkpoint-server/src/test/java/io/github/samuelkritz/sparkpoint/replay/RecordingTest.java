package io.github.samuelkritz.sparkpoint.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecordingTest {

    private static final BoundingBox AREA = new BoundingBox(39.0, -122.5, 40.5, -121.0);
    private static final Instant FROM = Instant.parse("2024-07-25T00:00:00Z");
    private static final Instant TO = Instant.parse("2024-07-28T00:00:00Z");
    private static final GeoPoint INSIDE = new GeoPoint(39.75, -121.75);

    private static FireDetection fire(GeoPoint place, Instant time) {
        return new FireDetection(place, time, Confidence.HIGH);
    }

    @Test
    void keepsItsObservationsInOrderAndCannotBeChangedThroughTheListGiven() {
        FireDetection first = fire(INSIDE, Instant.parse("2024-07-26T09:42:00Z"));
        FireDetection second = fire(INSIDE, Instant.parse("2024-07-25T21:12:00Z"));
        List<FireDetection> given = new ArrayList<>(List.of(first, second));

        Recording recording = new Recording(AREA, FROM, TO, true, given, List.of());
        given.clear();

        assertThat(recording.fireDetections()).containsExactly(first, second);
    }

    @Test
    void acceptsDetectionsOnTheEdgesOfItsAreaAndAtBothEndsOfItsSpan() {
        List<FireDetection> onTheEdges = List.of(
                fire(new GeoPoint(39.0, -122.5), FROM), fire(new GeoPoint(40.5, -121.0), TO));

        assertThat(new Recording(AREA, FROM, TO, true, onTheEdges, List.of()).fireDetections()).hasSize(2);
    }

    @Test
    void refusesADetectionOutsideItsArea() {
        FireDetection north = fire(new GeoPoint(40.6, -121.75), Instant.parse("2024-07-26T09:42:00Z"));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Recording(AREA, FROM, TO, true, List.of(north), List.of()))
                .withMessage("fire detection " + north + " is outside the recording's area");
    }

    @Test
    void refusesADetectionOutsideItsSpan() {
        FireDetection early = fire(INSIDE, Instant.parse("2024-07-24T23:59:59Z"));
        FireDetection late = fire(INSIDE, Instant.parse("2024-07-28T00:00:01Z"));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Recording(AREA, FROM, TO, true, List.of(early), List.of()))
                .withMessage("fire detection " + early + " is outside the recording's span");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Recording(AREA, FROM, TO, true, List.of(late), List.of()));
    }

    @Test
    void refusesASpanThatEndsBeforeItStarts() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Recording(AREA, TO, FROM, true, List.of(), List.of()))
                .withMessage("a recording's span cannot end (2024-07-25T00:00:00Z) before it starts (2024-07-28T00:00:00Z)");
    }

    @Test
    void acceptsASpanOfOneInstant() {
        assertThat(new Recording(AREA, FROM, FROM, true, List.of(), List.of()).from()).isEqualTo(FROM);
    }

    @Test
    void refusesAnAirQualityReadingOutsideItsArea() {
        AirQualityReading west = new AirQualityReading(new GeoPoint(39.75, -122.6), FROM, 80, Kind.FORECAST);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Recording(AREA, FROM, TO, true, List.of(), List.of(west)))
                .withMessage("air-quality reading " + west + " is outside the recording's area");
    }

    @Test
    void refusesAMeasuredReadingOutsideItsSpan() {
        AirQualityReading late = new AirQualityReading(INSIDE, Instant.parse("2024-07-28T01:00:00Z"), 80, Kind.OBSERVED);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Recording(AREA, FROM, TO, true, List.of(), List.of(late)))
                .withMessage("air-quality reading " + late + " is outside the recording's span");
    }

    @Test
    void acceptsAForecastWhoseDayStartedBeforeItsSpan() {
        // The span starts at 00:00 UTC on 25 July, which is still 24 July in California. The forecast
        // for 24 July starts at 07:00 UTC that day and covers the span's first seven hours.
        AirQualityReading dayBefore = new AirQualityReading(INSIDE, Instant.parse("2024-07-24T07:00:00Z"), 80, Kind.FORECAST);

        assertThat(new Recording(AREA, FROM, TO, true, List.of(), List.of(dayBefore)).airQualityReadings())
                .containsExactly(dayBefore);
    }

    @Test
    void refusesForecastsWhenItSaysNoneWereRecorded() {
        AirQualityReading forecast = new AirQualityReading(INSIDE, Instant.parse("2024-07-26T07:00:00Z"), 80, Kind.FORECAST);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Recording(AREA, FROM, TO, false, List.of(), List.of(forecast)))
                .withMessage("the recording says no forecasts were recorded, but it holds " + forecast);
    }

    @Test
    void refusesMissingParts() {
        assertThatNullPointerException().isThrownBy(() -> new Recording(null, FROM, TO, true, List.of(), List.of()));
        assertThatNullPointerException().isThrownBy(() -> new Recording(AREA, null, TO, true, List.of(), List.of()));
        assertThatNullPointerException().isThrownBy(() -> new Recording(AREA, FROM, null, true, List.of(), List.of()));
        assertThatNullPointerException().isThrownBy(() -> new Recording(AREA, FROM, TO, true, null, List.of()));
        assertThatNullPointerException().isThrownBy(() -> new Recording(AREA, FROM, TO, true, List.of(), null));
    }
}
