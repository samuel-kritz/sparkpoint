package io.github.samuelkritz.sparkpoint.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import io.github.samuelkritz.sparkpoint.rule.ObservationAgeLimits;
import io.github.samuelkritz.sparkpoint.rule.Observations;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// Times are written out so each window can be checked by eye against the limits: 24 hours for fire
// detections and 3 hours for air quality, the recommended values.
class DataSourcesTest {

    private static final BoundingBox AREA = new BoundingBox(39.0, -122.5, 40.5, -121.0);
    private static final Instant AT = Instant.parse("2024-07-26T19:00:00Z");
    private static final ObservationAgeLimits RECOMMENDED = new ObservationAgeLimits(24, 3);
    private static final GeoPoint PLACE = new GeoPoint(39.8, -121.6);

    private static final FireDetection FIRE = new FireDetection(PLACE, Instant.parse("2024-07-26T09:42:00Z"), Confidence.HIGH);
    private static final AirQualityReading MEASURED =
            new AirQualityReading(PLACE, Instant.parse("2024-07-26T18:00:00Z"), 120, Kind.OBSERVED);
    private static final AirQualityReading FORECAST =
            new AirQualityReading(PLACE, Instant.parse("2024-07-26T07:00:00Z"), 140, Kind.FORECAST);

    private final FakeFireSource fires = new FakeFireSource(new Fetched<>(List.of(FIRE)));
    private final FakeAirQualitySource air =
            new FakeAirQualitySource(new Fetched<>(List.of(MEASURED)), new Fetched<>(List.of(FORECAST)));
    private final DataSources sources = new DataSources(fires, air);

    @Test
    void asksForFireDetectionsOverTheAreaAsFarBackAsTheirAgeLimit() {
        sources.fetch(AREA, AT, RECOMMENDED);

        assertThat(fires.asked).containsExactly(
                new Asked(AREA, Instant.parse("2024-07-25T19:00:00Z"), AT));
    }

    @Test
    void asksForMeasuredAirQualityFromADayBackSoAQuietMonitorIsSeenAsOutdated() {
        sources.fetch(AREA, AT, RECOMMENDED);

        assertThat(air.askedMeasured).containsExactly(
                new Asked(AREA, Instant.parse("2024-07-25T19:00:00Z"), AT));
    }

    @Test
    void asksForMeasuredAirQualityAsFarBackAsItsAgeLimitWhenThatIsLongerThanADay() {
        sources.fetch(AREA, AT, new ObservationAgeLimits(24, 30));

        assertThat(air.askedMeasured).containsExactly(
                new Asked(AREA, Instant.parse("2024-07-25T13:00:00Z"), AT));
    }

    @Test
    void asksForTheForecastsCurrentAtTheTime() {
        sources.fetch(AREA, AT, RECOMMENDED);

        assertThat(air.askedForecasts).containsExactly(new Asked(AREA, AT, AT));
    }

    @Test
    void putsTogetherWhatEachSourceFetched() {
        Observations observations = sources.fetch(AREA, AT, RECOMMENDED);

        assertThat(observations).isEqualTo(new Observations(List.of(FIRE), List.of(MEASURED, FORECAST)));
    }

    @Test
    void marksEachUnavailableKindWithItsReasonAndKeepsTheOthers() {
        FakeFireSource down = new FakeFireSource(new Unavailable<>("FIRMS did not answer"));
        FakeAirQualitySource noForecasts = new FakeAirQualitySource(
                new Fetched<>(List.of(MEASURED)), new Unavailable<>("the recording has no forecasts"));

        Observations observations = new DataSources(down, noForecasts).fetch(AREA, AT, RECOMMENDED);

        assertThat(observations).isEqualTo(new Observations(
                List.of(), List.of(MEASURED), List.of(),
                Map.of(ObservationKind.FIRE_DETECTIONS, "FIRMS did not answer",
                        ObservationKind.AIR_QUALITY_FORECASTS, "the recording has no forecasts")));
    }

    @Test
    void marksMeasuredAirQualityUnavailableOnItsOwn() {
        FakeAirQualitySource noMeasurements = new FakeAirQualitySource(
                new Unavailable<>("AirNow refused the key"), new Fetched<>(List.of(FORECAST)));

        Observations observations = new DataSources(fires, noMeasurements).fetch(AREA, AT, RECOMMENDED);

        assertThat(observations.whyUnavailable(ObservationKind.MEASURED_AIR_QUALITY)).contains("AirNow refused the key");
        assertThat(observations.airQualityReadings()).containsExactly(FORECAST);
    }

    @Test
    void refusesASourceThatMixesUpMeasuredReadingsAndForecasts() {
        FakeAirQualitySource mixedUp =
                new FakeAirQualitySource(new Fetched<>(List.of(FORECAST)), new Fetched<>(List.of()));

        assertThatIllegalStateException()
                .isThrownBy(() -> new DataSources(fires, mixedUp).fetch(AREA, AT, RECOMMENDED))
                .withMessage("the air-quality source answered a request for measured readings with a forecast");

        FakeAirQualitySource mixedUpTheOtherWay =
                new FakeAirQualitySource(new Fetched<>(List.of()), new Fetched<>(List.of(MEASURED)));

        assertThatIllegalStateException()
                .isThrownBy(() -> new DataSources(fires, mixedUpTheOtherWay).fetch(AREA, AT, RECOMMENDED))
                .withMessage("the air-quality source answered a request for forecasts with a measured reading");
    }

    @Test
    void needsItsSourcesAndInputs() {
        assertThatNullPointerException().isThrownBy(() -> new DataSources(null, air));
        assertThatNullPointerException().isThrownBy(() -> new DataSources(fires, null));
        assertThatNullPointerException().isThrownBy(() -> sources.fetch(null, AT, RECOMMENDED));
        assertThatNullPointerException().isThrownBy(() -> sources.fetch(AREA, null, RECOMMENDED));
        assertThatNullPointerException().isThrownBy(() -> sources.fetch(AREA, AT, null));
    }

    // --- fakes ---

    private record Asked(BoundingBox area, Instant from, Instant to) {}

    private static final class FakeFireSource implements FireDataSource {

        private final SourceResult<FireDetection> answer;
        private final List<Asked> asked = new ArrayList<>();

        FakeFireSource(SourceResult<FireDetection> answer) {
            this.answer = answer;
        }

        @Override
        public SourceResult<FireDetection> fireDetections(BoundingBox area, Instant from, Instant to) {
            asked.add(new Asked(area, from, to));
            return answer;
        }
    }

    private static final class FakeAirQualitySource implements AirQualitySource {

        private final SourceResult<AirQualityReading> measured;
        private final SourceResult<AirQualityReading> forecasts;
        private final List<Asked> askedMeasured = new ArrayList<>();
        private final List<Asked> askedForecasts = new ArrayList<>();

        FakeAirQualitySource(SourceResult<AirQualityReading> measured, SourceResult<AirQualityReading> forecasts) {
            this.measured = measured;
            this.forecasts = forecasts;
        }

        @Override
        public SourceResult<AirQualityReading> measured(BoundingBox area, Instant from, Instant to) {
            askedMeasured.add(new Asked(area, from, to));
            return measured;
        }

        @Override
        public SourceResult<AirQualityReading> forecasts(BoundingBox area, Instant at) {
            askedForecasts.add(new Asked(area, at, at));
            return forecasts;
        }
    }
}
