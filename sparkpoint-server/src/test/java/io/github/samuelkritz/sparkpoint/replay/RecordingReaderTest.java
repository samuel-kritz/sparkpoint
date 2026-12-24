package io.github.samuelkritz.sparkpoint.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordingReaderTest {

    private static final String MANIFEST = """
            <recording forecasts="recorded">
                <area south="39.5" west="-122.2" north="40.0" east="-121.5"/>
                <span from="2024-07-25T00:00:00Z" to="2024-07-26T00:00:00Z"/>
            </recording>
            """;
    private static final String FIRE_HEADER = "time,latitude,longitude,confidence\n";
    private static final String AIR_QUALITY_HEADER = "time,latitude,longitude,aqi,kind\n";
    private static final String FORECAST_HEADER = "issued,time,latitude,longitude,aqi\n";

    @TempDir
    Path folder;

    private Path write(String manifest, String fires, String air) throws IOException {
        return write(manifest, fires, air, FORECAST_HEADER);
    }

    private Path write(String manifest, String fires, String air, String forecasts) throws IOException {
        Files.writeString(folder.resolve("recording.xml"), manifest);
        Files.writeString(folder.resolve("fire-detections.csv"), fires);
        Files.writeString(folder.resolve("air-quality-readings.csv"), air);
        if (forecasts != null) {
            Files.writeString(folder.resolve("air-quality-forecasts.csv"), forecasts);
        }
        return folder;
    }

    private static List<String> problemsReading(Path folder) {
        return catchThrowableOfType(InvalidRecordingException.class, () -> RecordingReader.read(folder)).problems();
    }

    @Test
    void readsTheHandMadeTestRecording() throws URISyntaxException {
        Path handMade = Path.of(RecordingReaderTest.class.getResource("/recordings/chico-hand-made").toURI());

        // Written out from the files by hand, value by value.
        Recording expected = new Recording(
                new BoundingBox(39.5, -122.2, 40.0, -121.5),
                Instant.parse("2024-07-25T00:00:00Z"),
                Instant.parse("2024-07-26T00:00:00Z"),
                true,
                List.of(
                        new FireDetection(new GeoPoint(39.85, -121.65), Instant.parse("2024-07-25T09:42:00Z"), Confidence.HIGH),
                        new FireDetection(new GeoPoint(39.86, -121.64), Instant.parse("2024-07-25T09:42:00Z"), Confidence.NOMINAL),
                        new FireDetection(new GeoPoint(39.9, -121.6), Instant.parse("2024-07-25T21:12:00Z"), Confidence.LOW)),
                List.of(
                        new AirQualityReading(new GeoPoint(39.73, -121.84), Instant.parse("2024-07-25T18:00:00Z"), 62, Kind.OBSERVED),
                        new AirQualityReading(new GeoPoint(39.73, -121.84), Instant.parse("2024-07-25T19:00:00Z"), 154, Kind.OBSERVED),
                        new AirQualityReading(new GeoPoint(39.6, -122.0), Instant.parse("2024-07-25T19:00:00Z"), 48, Kind.OBSERVED)),
                List.of(new IssuedForecast(Instant.parse("2024-07-24T22:00:00Z"), new AirQualityReading(
                        new GeoPoint(39.75, -121.85), Instant.parse("2024-07-25T07:00:00Z"), 95, Kind.FORECAST))));

        assertThat(RecordingReader.read(handMade)).isEqualTo(expected);
    }

    @Test
    void readsARecordingWithNoObservationsAndNoForecasts() throws IOException {
        Recording recording = RecordingReader.read(write(
                MANIFEST.replace("\"recorded\"", "\"notRecorded\""), FIRE_HEADER, AIR_QUALITY_HEADER, null));

        assertThat(recording.forecastsRecorded()).isFalse();
        assertThat(recording.fireDetections()).isEmpty();
        assertThat(recording.airQualityReadings()).isEmpty();
        assertThat(recording.forecasts()).isEmpty();
    }

    @Test
    void acceptsWindowsLineEndingsAndNoFinalNewline() throws IOException {
        Recording recording = RecordingReader.read(write(MANIFEST,
                "time,latitude,longitude,confidence\r\n2024-07-25T09:42:00Z,39.85,-121.65,high", AIR_QUALITY_HEADER));

        assertThat(recording.fireDetections()).hasSize(1);
    }

    @Test
    void refusesANullFolder() {
        assertThatNullPointerException().isThrownBy(() -> RecordingReader.read(null));
    }

    @Nested
    class AFolderWithProblems {

        @Test
        void listsEveryBadRowWithItsFileAndLine() throws IOException {
            List<String> problems = problemsReading(write(MANIFEST,
                    FIRE_HEADER
                            + "2024-07-25T09:42:00Z,39.85,-121.65,medium\n"
                            + "2024-07-25 09:42,39.85,-121.65,high\n"
                            + "2024-07-25T09:42:00+02:00,39.85,-121.65,high\n"
                            + "2024-07-25T09:42:00Z,39.85,-121.65\n"
                            + "\n"
                            + "2024-07-25T09:42:00Z,north,-121.65,high\n"
                            + "2024-07-25T09:42:00Z,95.0,-121.65,high\n",
                    AIR_QUALITY_HEADER
                            + "2024-07-25T18:00:00Z,39.73,-121.84,-5,observed\n"
                            + "2024-07-25T18:00:00Z,39.73,-121.84,62.5,observed\n"
                            + "2024-07-25T18:00:00Z,39.73,-121.84,62,measured\n"
                            + "2024-07-25T07:00:00Z,39.73,-121.84,62,forecast\n",
                    FORECAST_HEADER
                            + "24 July,2024-07-25T07:00:00Z,39.75,-121.85,95\n"
                            + "2024-07-24T22:00:00Z,2024-07-25,39.75,-121.85,95\n"));

            assertThat(problems).containsExactly(
                    "fire-detections.csv line 2: confidence must be low, nominal or high, but was \"medium\"",
                    "fire-detections.csv line 3: time must be a UTC time such as 2024-07-25T09:42:00Z, but was \"2024-07-25 09:42\"",
                    "fire-detections.csv line 4: time must be a UTC time such as 2024-07-25T09:42:00Z, but was \"2024-07-25T09:42:00+02:00\"",
                    "fire-detections.csv line 5: expected 4 values (time,latitude,longitude,confidence), but found 3",
                    "fire-detections.csv line 6: is blank",
                    "fire-detections.csv line 7: latitude must be a number, but was \"north\"",
                    "fire-detections.csv line 8: latitude must be between -90.0 and 90.0 degrees, but was 95.0",
                    "air-quality-readings.csv line 2: an AQI cannot be negative, but was -5",
                    "air-quality-readings.csv line 3: aqi must be a whole number, but was \"62.5\"",
                    "air-quality-readings.csv line 4: kind must be observed, but was \"measured\"; forecasts go in"
                            + " air-quality-forecasts.csv",
                    "air-quality-readings.csv line 5: kind must be observed, but was \"forecast\"; forecasts go in"
                            + " air-quality-forecasts.csv",
                    "air-quality-forecasts.csv line 2: issued must be a UTC time such as 2024-07-25T09:42:00Z, but was \"24 July\"",
                    "air-quality-forecasts.csv line 3: time must be a UTC time such as 2024-07-25T09:42:00Z, but was \"2024-07-25\"");
        }

        @Test
        void refusesAWrongOrMissingHeader() throws IOException {
            List<String> problems = problemsReading(write(MANIFEST, "latitude,longitude,time,confidence\n", ""));

            assertThat(problems).containsExactly(
                    "fire-detections.csv line 1: the header must be \"time,latitude,longitude,confidence\", but was"
                            + " \"latitude,longitude,time,confidence\"",
                    "air-quality-readings.csv is empty: it needs the header \"time,latitude,longitude,aqi,kind\"");
        }

        @Test
        void namesEveryMissingFile() {
            assertThat(problemsReading(folder)).containsExactly(
                    "recording.xml is missing", "fire-detections.csv is missing", "air-quality-readings.csv is missing");
        }

        @Test
        void needsTheForecastFileOnlyWhenTheManifestSaysForecastsWereRecordedAndRefusesForecastsOtherwise()
                throws IOException {
            assertThat(problemsReading(write(MANIFEST, FIRE_HEADER, AIR_QUALITY_HEADER, null)))
                    .containsExactly("air-quality-forecasts.csv is missing");
            assertThat(problemsReading(write(MANIFEST.replace("\"recorded\"", "\"notRecorded\""), FIRE_HEADER,
                            AIR_QUALITY_HEADER, FORECAST_HEADER + "2024-07-24T22:00:00Z,2024-07-25T07:00:00Z,39.75,-121.85,95\n")))
                    .singleElement().asString().startsWith("the recording says no forecasts were recorded, but it holds ");
        }

        @Test
        void reportsAManifestThatDoesNotMatchTheSchemaWithItsLine() throws IOException {
            List<String> problems = problemsReading(write("""
                    <recording forecasts="maybe">
                        <area south="39.5" west="-122.2" north="40.0" east="-121.5"/>
                        <span from="2024-07-25T00:00:00+02:00" to="2024-07-26T00:00:00Z"/>
                    </recording>
                    """, FIRE_HEADER, AIR_QUALITY_HEADER));

            // The schema checker words each bad value two ways, so each line appears twice.
            assertThat(problems).isNotEmpty().allSatisfy(problem -> assertThat(problem).satisfiesAnyOf(
                    p -> assertThat(p).startsWith("recording.xml line 1: ").contains("'maybe'"),
                    p -> assertThat(p).startsWith("recording.xml line 3: ").contains("'2024-07-25T00:00:00+02:00'")));
            assertThat(problems).anySatisfy(problem -> assertThat(problem).startsWith("recording.xml line 1: "));
            assertThat(problems).anySatisfy(problem -> assertThat(problem).startsWith("recording.xml line 3: "));
        }

        @Test
        void reportsAnImpossibleArea() throws IOException {
            List<String> problems = problemsReading(write(
                    MANIFEST.replace("west=\"-122.2\"", "west=\"-121.0\""), FIRE_HEADER, AIR_QUALITY_HEADER));

            assertThat(problems).containsExactly("recording.xml: the west edge (-121.0) is east of the east edge (-121.5);"
                    + " a box that crosses the antimeridian (180 degrees longitude) is not supported");
        }

        @Test
        void reportsASpanTimeTheSchemaAcceptsButIsNotAnInstant() throws IOException {
            List<String> problems = problemsReading(write(
                    MANIFEST.replace("2024-07-26T00:00:00Z", "10000-01-01T00:00:00Z"), FIRE_HEADER, AIR_QUALITY_HEADER));

            assertThat(problems).singleElement().asString().startsWith("recording.xml: ").contains("10000-01-01T00:00:00Z");
        }

        @Test
        void reportsAnObservationOutsideTheRecording() throws IOException {
            List<String> problems = problemsReading(write(MANIFEST,
                    FIRE_HEADER + "2024-07-26T09:42:00Z,39.85,-121.65,high\n", AIR_QUALITY_HEADER));

            assertThat(problems).containsExactly("fire detection " + new FireDetection(new GeoPoint(39.85, -121.65),
                    Instant.parse("2024-07-26T09:42:00Z"), Confidence.HIGH) + " is outside the recording's span");
        }
    }
}
