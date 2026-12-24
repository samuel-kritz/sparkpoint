package io.github.samuelkritz.sparkpoint.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samuelkritz.sparkpoint.cli.CommandRun.Result;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs the whole {@code timeline} command. Most tests write a small recording of their own around the
 * hand-made chain, so that each has only the observations it is about. The chain's distances and delays
 * are worked out by hand in {@link CommandLineTest}.
 */
class TimelineCommandTest {

    private static final String CHAIN = resource("/chains/chico-hand-made/chain.xml");
    private static final String RULES = resource("/chains/chico-hand-made/rules.xml");
    /** 0.03 degrees of latitude, 3.3 km, north of the orchard. */
    private static final String FIRE_NEAR_ORCHARD = "2024-07-25T09:42:00Z,39.85,-121.65,high\n";

    private static final String NO_AIR = "missing: air quality (no air monitor within 10 km)";
    private static final String NO_FORECAST =
            "missing: air quality forecast (no air-quality forecast within 10 km)";

    @TempDir
    Path recording;

    private static String resource(String name) {
        try {
            return Path.of(TimelineCommandTest.class.getResource(name).toURI()).toString();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Covers 24 to 26 July, so every step on 25 and 26 July has the day of detections it needs. */
    private void record(String fires, String readings) throws IOException {
        Files.writeString(recording.resolve("recording.xml"), """
                <recording forecasts="recorded">
                    <area south="39.5" west="-122.2" north="40.0" east="-121.5"/>
                    <span from="2024-07-24T00:00:00Z" to="2024-07-27T00:00:00Z"/>
                </recording>
                """);
        Files.writeString(recording.resolve("fire-detections.csv"), "time,latitude,longitude,confidence\n" + fires);
        Files.writeString(recording.resolve("air-quality-readings.csv"), "time,latitude,longitude,aqi,kind\n" + readings);
        Files.writeString(recording.resolve("air-quality-forecasts.csv"), "issued,time,latitude,longitude,aqi\n");
    }

    private Result timeline(String from, String to, String every) {
        return CommandRun.of("timeline", CHAIN, "--rules", RULES, "--replay", recording.toString(),
                "--from", from, "--to", to, "--every", every);
    }

    @Test
    void printsTheWholeChainAtTheFirstStepThenOnlyWhatChanged() throws IOException {
        record(FIRE_NEAR_ORCHARD, "");

        Result result = timeline("2024-07-25T06:00:00Z", "2024-07-25T12:00:00Z", "6h");

        String nothingKnown = NO_AIR + "; " + NO_FORECAST;
        assertThat(result.err()).isEmpty();
        assertThat(result.out()).isEqualTo(String.join("\n",
                "2024-07-25T06:00:00Z",
                "IMPACT  0 of 5 nodes affected (0 disrupted, 0 delayed); 0 on watch; 5 with missing data",
                "",
                "NODE     STATUS  DELAY  WHY",
                "bees     CLEAR   -      " + nothingKnown,
                "hives    CLEAR   -      " + nothingKnown,
                "orchard  CLEAR   -      " + nothingKnown,
                "huller   CLEAR   -      " + nothingKnown,
                "store    CLEAR   -      " + nothingKnown,
                "",
                "ROUTE              STATUS  WHY",
                "bees -> orchard    CLEAR   -",
                "hives -> huller    CLEAR   -",
                "orchard -> huller  CLEAR   -",
                "huller -> store    CLEAR   -",
                "",
                "2024-07-25T12:00:00Z",
                "IMPACT  3 of 5 nodes affected (1 disrupted, 2 delayed); 0 on watch; 5 with missing data;"
                        + " longest delay 74.75 h",
                "",
                "NODE     STATUS              DELAY    WHY",
                "orchard  CLEAR -> DISRUPTED  72 h     fire proximity 3.3 km (disrupted within 5 km);"
                        + " route bees -> orchard disrupted; " + nothingKnown,
                "huller   CLEAR -> DELAYED    72.75 h  route orchard -> huller disrupted;"
                        + " upstream orchard disrupted; " + nothingKnown,
                "store    CLEAR -> DELAYED    74.75 h  upstream huller delayed; " + nothingKnown,
                "",
                "ROUTE              STATUS              WHY",
                "bees -> orchard    CLEAR -> DISRUPTED  route fire proximity 3.3 km (disrupted within 4 km)",
                "orchard -> huller  CLEAR -> DISRUPTED  route fire proximity 3.3 km (disrupted within 4 km)",
                "",
                "END  2 steps, the last at 2024-07-25T12:00:00Z; 1 with changes",
                ""));
        assertThat(result.exitCode()).isZero();
    }

    /** The part of the output from the given step's time up to the next step or the end. */
    private static String step(Result result, String time) {
        assertThat(result.out()).contains("\n" + time + "\n");
        String rest = result.out().substring(result.out().indexOf("\n" + time + "\n") + 1);
        int end = rest.indexOf("\n\n2024-");
        return rest.substring(0, end < 0 ? rest.indexOf("\n\nEND") : end);
    }

    @Test
    void showsAReasonThatIsNewAtTheSameStatusWithoutAnArrowAndLeavesOutATableWithNoChanges() throws IOException {
        record(FIRE_NEAR_ORCHARD, """
                2024-07-25T06:00:00Z,39.73,-121.84,62,observed
                2024-07-25T12:00:00Z,39.73,-121.84,62,observed
                2024-07-25T18:00:00Z,39.73,-121.84,154,observed
                """);

        Result result = timeline("2024-07-25T12:00:00Z", "2024-07-25T18:00:00Z", "6h");

        // The monitor stands at the huller, which the fire already delays, and 4.4 km from hives.
        assertThat(step(result, "2024-07-25T18:00:00Z")).isEqualTo(String.join("\n",
                "2024-07-25T18:00:00Z",
                "IMPACT  3 of 5 nodes affected (1 disrupted, 2 delayed); 1 on watch; 5 with missing data;"
                        + " longest delay 74.75 h",
                "",
                "NODE    STATUS          DELAY    WHY",
                "hives   CLEAR -> WATCH  -        air quality AQI 154 (watch from 101); " + NO_FORECAST,
                "huller  DELAYED         72.75 h  air quality AQI 154 (watch from 101);"
                        + " route orchard -> huller disrupted; upstream orchard disrupted; " + NO_FORECAST));
    }

    @Test
    void showsTheSameRuleCrossingItsNextLevel() throws IOException {
        // Nothing is upstream of hives, so the air-quality rule is all that changes there.
        record("", """
                2024-07-25T12:00:00Z,39.73,-121.84,154,observed
                2024-07-25T18:00:00Z,39.73,-121.84,205,observed
                """);

        Result result = timeline("2024-07-25T12:00:00Z", "2024-07-25T18:00:00Z", "6h");

        assertThat(step(result, "2024-07-25T18:00:00Z"))
                .contains("\nhives   WATCH -> DISRUPTED  -      air quality AQI 205 (disrupted from 201); " + NO_FORECAST);
    }

    @Test
    void showsDataThatStopsBeingMissing() throws IOException {
        record("", "2024-07-25T12:00:00Z,39.73,-121.84,62,observed\n");

        Result result = timeline("2024-07-25T11:00:00Z", "2024-07-25T12:00:00Z", "1h");

        assertThat(step(result, "2024-07-25T12:00:00Z")).endsWith(String.join("\n",
                "NODE    STATUS  DELAY  WHY",
                "hives   CLEAR   -      " + NO_FORECAST,
                "huller  CLEAR   -      " + NO_FORECAST));
    }

    @Test
    void saysNothingWhenOnlyMeasuredValuesMove() throws IOException {
        // The second fire is 2.2 km from the orchard, not 3.3 km, and the smoke thickens from 154 to 160.
        record(FIRE_NEAR_ORCHARD + "2024-07-25T17:00:00Z,39.84,-121.65,high\n", """
                2024-07-25T12:00:00Z,39.73,-121.84,154,observed
                2024-07-25T18:00:00Z,39.73,-121.84,160,observed
                """);

        Result result = timeline("2024-07-25T12:00:00Z", "2024-07-25T18:00:00Z", "6h");

        assertThat(result.out()).endsWith("\n\nEND  2 steps, the last at 2024-07-25T18:00:00Z; 0 with changes\n")
                .doesNotContain("\n2024-07-25T18:00:00Z\n");
    }

    @Test
    void saysNothingWhileDataStaysMissingEvenIfTheTimesInTheExplanationMove() {
        // Both steps are less than a day into this recording, so fire detections are unavailable at both,
        // and the explanation names the time asked for, which is different at each.
        Result result = CommandRun.of("timeline", CHAIN, "--rules", RULES,
                "--replay", resource("/recordings/chico-hand-made"),
                "--from", "2024-07-25T12:00:00Z", "--to", "2024-07-25T13:00:00Z", "--every", "30m");

        assertThat(result.out()).contains("(2024-07-24T12:00:00Z to 2024-07-25T12:00:00Z)")
                .endsWith("\n\nEND  3 steps, the last at 2024-07-25T13:00:00Z; 0 with changes\n");
    }

    /**
     * The first demo, end to end: the same command as in the README. The golden file was worked out from
     * the recording by a separate script, not with SparkPoint. When the output is meant to change, work
     * out the lines that differ independently too, rather than copying what the command prints.
     */
    @Test
    void tellsTheStoryOfTheParkFireAsInTheGoldenFile() throws IOException {
        String samples = Path.of("..", "samples").toString();
        Result result = CommandRun.of("timeline", samples + "/almond-chain.xml", "--rules", samples + "/rules.xml",
                "--replay", samples + "/recordings/park-fire-2024",
                "--from", "2024-07-24T00:00:00Z", "--to", "2024-08-01T00:00:00Z", "--every", "3h");

        // A checkout on Windows may have changed the line endings.
        String golden = Files.readString(Path.of(resource("/golden/park-fire-timeline.txt"))).replace("\r\n", "\n");
        assertThat(result.out()).isEqualTo(golden);
        assertThat(result.err()).isEmpty();
        assertThat(result.exitCode()).isZero();
    }

    @Test
    void neverStepsPastTheEndTime() throws IOException {
        record("", "");

        Result result = timeline("2024-07-25T06:00:00Z", "2024-07-25T17:59:59Z", "6h");

        assertThat(result.out()).endsWith("\nEND  2 steps, the last at 2024-07-25T12:00:00Z; 0 with changes\n");
    }
}
