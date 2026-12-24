package io.github.samuelkritz.sparkpoint.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import io.github.samuelkritz.sparkpoint.cli.CommandRun.Result;
import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.replay.Recording;
import io.github.samuelkritz.sparkpoint.replay.RecordingReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Runs the whole {@code record} command on small extracts laid out as the public bulk files are, and
 * reads back the recording it makes. The places and monitors are real; times and values are edited so
 * that each row shows one thing.
 */
class RecordCommandTest {

    private static final String AREA = "39.6,-122.0,40.1,-121.5";
    private static final String FROM = "2024-07-25T19:00:00Z";
    private static final String TO = "2024-07-25T21:00:00Z";

    private static final String FIRMS = """
            latitude,longitude,bright_ti4,scan,track,acq_date,acq_time,satellite,instrument,confidence,version,bright_ti5,frp,daynight,type
            47.47476,-102.98878,310.59,0.77,0.77,2024-01-01,0734,N,VIIRS,n,2,266.1,1.59,N,0
            40.08268,-121.84407,330.1,0.53,0.67,2024-07-25,2002,N,VIIRS,l,2,301.8,111.17,D,0
            39.97896,-121.82269,351.19,0.49,0.4,2024-07-25,1900,N,VIIRS,n,2,323.34,41.09,D,0
            39.98729,-121.82573,367,0.49,0.4,2024-07-25,1859,N,VIIRS,h,2,327.7,78.18,D,0
            39.98729,-121.82573,367,0.49,0.4,2024-07-25,2101,N,VIIRS,h,2,327.7,78.18,D,0
            39.59999,-121.82573,367,0.49,0.4,2024-07-25,2002,N,VIIRS,h,2,327.7,78.18,D,0
            39.70001,-121.80001,310.2,0.4,0.4,2024-07-25,2002,N,VIIRS,h,2,300.1,1.3,D,1
            39.70002,-121.80002,310.2,0.4,0.4,2024-07-25,2002,N,VIIRS,h,2,300.1,1.3,D,2
            39.70003,-121.80003,310.2,0.4,0.4,2024-07-25,2002,N,VIIRS,h,2,300.1,1.3,D,3
            19.40455,-155.28928,367,0.38,0.43,2024-12-31,2313,N,VIIRS,l,2,378.38,561.14,D,1
            """;
    /** The other satellite's file, with the columns in another order and confidence spelled out. */
    private static final String FIRMS_REORDERED = """
            type,confidence,acq_time,acq_date,longitude,latitude
            0,nominal,0646,2024-01-01,-80.00159,37.27382
            0,high,2100,2024-07-25,-121.84631,39.99528
            0,low,2002,2024-07-25,-121.84407,40.08268
            0,nominal,2036,2024-07-25,-121.86527,40.0696
            0,nominal,2336,2024-12-31,-155.28468,19.41376
            """;
    private static final String AIRNOW_HEADER = "\"AQSID\",\"SiteName\",\"Status\",\"EPARegion\",\"Latitude\",\"Longitude\","
            + "\"Elevation\",\"GMTOffset\",\"CountryCode\",\"StateName\",\"ValidDate\",\"ValidTime\",\"DataSource\","
            + "\"ReportingArea_PipeDelimited\",\"OZONE_AQI\",\"PM10_AQI\",\"PM25_AQI\",\"NO2_AQI\"\r\n";

    @TempDir
    Path folder;

    private Path fires;
    private Path otherFires;
    private Path air;
    private Path recording;

    private static String airRow(String id, String name, String latitude, String longitude, String time, String aqis) {
        return "\"" + String.join("\",\"", id, name, "Active", "R9", latitude, longitude, "62.8", "-8", "US", "CA",
                "07/25/2024", time, "California Air Resources Board", "Chico") + "\"," + aqis + "\r\n";
    }

    private static String chico(String time, String aqis) {
        return airRow("060070008", "Chico -  East", "39.76168", "-121.84047", time, aqis);
    }

    @BeforeEach
    void writeBulkFiles() throws IOException {
        fires = Files.writeString(folder.resolve("snpp.csv"), FIRMS);
        otherFires = Files.writeString(folder.resolve("jpss1.csv"), FIRMS_REORDERED);
        air = Files.createDirectory(folder.resolve("airnow"));
        Files.writeString(air.resolve("HourlyAQObs_2024072519.dat"), AIRNOW_HEADER
                + chico("19:00", "\"44\",\"57\",\"52\",\"2\"")
                + airRow("060070007", "Paradise, Airport", "39.708454", "-121.617309", "19:00", "\"31\",\"\",\"\",\"\"")
                + airRow("060072001", "Paradise - Birch Street", "39.7539", "-121.6244", "19:00", "\"\",\"\",\"\",\"\"")
                + airRow("060074001", "Gridley", "39.32756", "-121.66881", "19:00", "\"\",\"\",\"56\",\"\""));
        Files.writeString(air.resolve("HourlyAQObs_2024072520.dat"), AIRNOW_HEADER
                + chico("20:00", "\"\",\"\",\"676\",\"\""));
        Files.writeString(air.resolve("HourlyAQObs_2024072521.dat"), AIRNOW_HEADER
                + chico("21:00", "\"12\",\"0\",\"9\",\"80\""));
        recording = folder.resolve("recording");
    }

    private Result record() {
        return CommandRun.of("record", "--fires", fires.toString(), "--fires", otherFires.toString(), "--air", air.toString(),
                "--area", AREA, "--from", FROM, "--to", TO, "--out", recording.toString());
    }

    private static FireDetection fire(double latitude, double longitude, String time, Confidence confidence) {
        return new FireDetection(new GeoPoint(latitude, longitude), Instant.parse("2024-07-25T" + time + ":00Z"), confidence);
    }

    private static AirQualityReading reading(double latitude, double longitude, String time, int aqi) {
        return new AirQualityReading(
                new GeoPoint(latitude, longitude), Instant.parse("2024-07-25T" + time + ":00Z"), aqi, Kind.OBSERVED);
    }

    @Test
    void recordsTheVegetationFiresAndHighestAqiPerMonitorAndHourInsideTheAreaAndSpan() {
        Result result = record();

        assertThat(result.err()).isEmpty();
        assertThat(result.out()).isEqualTo("recorded 5 fire detections and 4 air-quality readings in " + recording + "\n");
        assertThat(result.exitCode()).isZero();
        // Picked out of the extracts by hand, in time order. Both satellites saw the fire at 20:02, and both stay.
        assertThat(RecordingReader.read(recording)).isEqualTo(new Recording(
                new BoundingBox(39.6, -122.0, 40.1, -121.5),
                Instant.parse(FROM),
                Instant.parse(TO),
                false,
                List.of(
                        fire(39.97896, -121.82269, "19:00", Confidence.NOMINAL),
                        fire(40.08268, -121.84407, "20:02", Confidence.LOW),
                        fire(40.08268, -121.84407, "20:02", Confidence.LOW),
                        fire(40.0696, -121.86527, "20:36", Confidence.NOMINAL),
                        fire(39.99528, -121.84631, "21:00", Confidence.HIGH)),
                List.of(
                        reading(39.76168, -121.84047, "19:00", 57),
                        reading(39.708454, -121.617309, "19:00", 31),
                        reading(39.76168, -121.84047, "20:00", 676),
                        reading(39.76168, -121.84047, "21:00", 80))));
    }

    private void assertRefused(Result result, String... problems) {
        assertThat(result.err()).isEqualTo(String.join("\n", problems) + "\n");
        assertThat(result.out()).isEmpty();
        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(recording).doesNotExist();
    }

    @Test
    void refusesFilesWithHoursOrDaysMissingRatherThanMakeThemLookClear() throws IOException {
        Path hour = air.resolve("HourlyAQObs_2024072520.dat");
        Files.delete(hour);
        // Starts on the first day after the span.
        Files.writeString(otherFires, """
                latitude,longitude,acq_date,acq_time,confidence,type
                39.7,-121.8,2024-07-26,0,n,0
                """);

        assertRefused(record(),
                otherFires + ": has detections from 2024-07-26 to 2024-07-26, which is not all of the time to record",
                hour + ": no such file");

        // Files cut short after the header.
        Files.writeString(fires, FIRMS.lines().limit(1).toList().getFirst());
        Files.writeString(hour, AIRNOW_HEADER);
        Files.writeString(otherFires, """
                latitude,longitude,acq_date,acq_time,confidence,type
                39.7,-121.8,2024-07-20,0,n,0
                39.7,-121.8,2024-07-24,0,n,0
                """);

        assertRefused(record(),
                fires + ": has a header but no rows",
                otherFires + ": has detections from 2024-07-20 to 2024-07-24, which is not all of the time to record",
                hour + ": has a header but no rows");
    }

    @Test
    void refusesADayOnWhichNoSatelliteSawAnythingAnywhere() throws IOException {
        // Both files reach past the span on each side, but only one has the 25th, and neither the 26th.
        String header = "latitude,longitude,acq_date,acq_time,confidence,type\n";
        String start = "47.4,-102.9,2024-07-24,734,n,0\n";
        String end = "47.4,-102.9,2024-07-27,734,n,0\n";
        Files.writeString(fires, header + start + "47.4,-102.9,2024-07-25,734,n,2\n" + end);
        Files.writeString(otherFires, header + start + end);
        for (int hour = 0; hour <= 2; hour++) {
            Files.writeString(air.resolve("HourlyAQObs_202407260" + hour + ".dat"), AIRNOW_HEADER
                    + chico("0" + hour + ":00", "\"44\",\"\",\"\",\"\"").replace("07/25/2024", "07/26/2024"));
        }
        for (int hour = 22; hour <= 23; hour++) {
            Files.writeString(air.resolve("HourlyAQObs_20240725" + hour + ".dat"), AIRNOW_HEADER
                    + chico(hour + ":00", "\"44\",\"\",\"\",\"\""));
        }

        Result result = CommandRun.of("record", "--fires", fires.toString(), "--fires", otherFires.toString(),
                "--air", air.toString(), "--area", AREA, "--from", "2024-07-25T22:00:00Z", "--to", "2024-07-26T02:00:00Z",
                "--out", recording.toString());

        assertRefused(result, "2024-07-26: no FIRMS file has any detections on this day, so the satellites may have been out");
    }

    @Test
    void listsEveryBadLineInEveryFile() throws IOException {
        String header = "latitude,longitude,acq_date,acq_time,confidence,type\n";
        Files.writeString(fires, header
                + "north,-121.8,2024-07-25,1900,n,0\n"
                + "91,-121.8,2024-07-25,1900,n,0\n"
                + "39.7,-121.8,25/07/2024,1900,n,0\n"
                + "39.7,-121.8,2024-07-25,1960,n,0\n"
                + "39.7,-121.8,2024-07-25,7pm,n,0\n"
                + "39.7,-121.8,2024-07-25,1900,medium,0\n"
                + "39.7,-121.8,2024-07-25,1900,n\n");
        Files.writeString(otherFires, "latitude,longitude,acq_date,acq_time\n");
        Path nineteen = air.resolve("HourlyAQObs_2024072519.dat");
        Files.writeString(nineteen, AIRNOW_HEADER
                + chico("20:00", "\"44\",\"\",\"\",\"\"")
                + chico("7pm", "\"44\",\"\",\"\",\"\"")
                + chico("19:00", "\"44\",\"high\",\"\",\"\""));

        Result result = record();

        String number = fires + " line ";
        assertThat(result.err().lines()).satisfiesExactly(
                line -> assertThat(line).isEqualTo(number + "2: latitude must be a number, but was \"north\""),
                line -> assertThat(line).startsWith(number + "3: ").contains("latitude", "91"),
                line -> assertThat(line).isEqualTo(
                        number + "4: acq_date must be a date such as 2024-07-25, but was \"25/07/2024\""),
                line -> assertThat(line).isEqualTo(number + "5: acq_time must be a time such as 0942, but was \"1960\""),
                line -> assertThat(line).isEqualTo(number + "6: acq_time must be a time such as 0942, but was \"7pm\""),
                line -> assertThat(line).isEqualTo(
                        number + "7: confidence must be l, n or h, or low, nominal or high, but was \"medium\""),
                line -> assertThat(line).isEqualTo(number + "8: expected 6 values, but found 5"),
                line -> assertThat(line).isEqualTo(otherFires + " line 1: the header has no confidence, type"),
                line -> assertThat(line).isEqualTo(
                        nineteen + " line 2: the reading is for 2024-07-25T20:00:00Z, not the hour in the file's name"),
                line -> assertThat(line).isEqualTo(nineteen + " line 3: ValidDate and ValidTime must be a time such as"
                        + " 07/25/2024 19:00, but were \"07/25/2024 7pm\""),
                line -> assertThat(line).isEqualTo(nineteen + " line 4: PM10_AQI must be a whole number, but was \"high\""));
        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(recording).doesNotExist();
    }

    @Test
    void saysWhichFileIsNotReadableText() throws IOException {
        // The byte 0xFF never appears in UTF-8 text.
        Files.write(fires, new byte[] {'l', (byte) 0xFF});

        Result result = record();

        assertThat(result.err()).startsWith(fires + ": ").hasLineCount(1);
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    void neverWritesOverAnExistingFolder() throws IOException {
        Path kept = Files.writeString(Files.createDirectory(recording).resolve("recording.xml"), "mine");

        Result result = record();

        assertThat(result.err()).isEqualTo(recording + ": already exists; give a new folder for the recording\n");
        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(kept).hasContent("mine");
        assertThat(recording.resolve("fire-detections.csv")).doesNotExist();
    }

    @ParameterizedTest
    @MethodSource("badArguments")
    void refusesBadArguments(String option, String value, String problem) {
        List<String> args = new ArrayList<>(List.of("record", "--fires", "f.csv", "--air", "a", "--area", AREA,
                "--from", FROM, "--to", TO, "--out", "out"));
        int at = args.indexOf(option);
        if (value == null) {
            args.subList(at, at + 2).clear();
        } else {
            args.set(at + 1, value);
        }

        Result result = CommandRun.of(args.toArray(String[]::new));

        assertThat(result.err()).startsWith(problem + "\nusage: ");
        assertThat(result.out()).isEmpty();
        assertThat(result.exitCode()).isEqualTo(2);
    }

    static Stream<Arguments> badArguments() {
        String area = "--area must be south,west,north,east in degrees, such as 39.5,-122.2,40.0,-121.5, but was ";
        return Stream.of(
                arguments("--fires", null, "--fires is missing"),
                arguments("--out", null, "--out is missing"),
                arguments("--area", "39.6,-122.0,40.1", area + "\"39.6,-122.0,40.1\""),
                arguments("--area", "a,b,c,d", area + "\"a,b,c,d\""),
                arguments("--area", "41,-122,40,-121", "--area: the south edge (41.0) cannot be north of the north edge (40.0)"),
                arguments("--to", "2024-07-25T18:00:00Z", "--to cannot be before --from"),
                arguments("--from", "2024-07-25", "--from must be a UTC time such as 2024-07-25T19:00:00Z, but was \"2024-07-25\""));
    }

    @Test
    void takesNoFileOutsideAnOption() {
        Result result = CommandRun.of("record", "f.csv");

        assertThat(result.err()).startsWith("unexpected argument \"f.csv\"\nusage: ");
        assertThat(result.exitCode()).isEqualTo(2);
    }
}
