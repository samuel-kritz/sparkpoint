package io.github.samuelkritz.sparkpoint.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import io.github.samuelkritz.sparkpoint.cli.CommandRun.Result;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Runs the whole command on real files and checks what it prints and its exit code. */
class CommandLineTest {

    private static final String CHAIN = resource("/chains/chico-hand-made/chain.xml");
    private static final String RULES = resource("/chains/chico-hand-made/rules.xml");
    private static final String RECORDING = resource("/recordings/chico-hand-made");
    /** The end of the recording's span, the only time a full day of readings lies inside it. */
    private static final String AT = "2024-07-26T00:00:00Z";

    private static Result run(String... args) {
        return CommandRun.of(args);
    }

    private static String resource(String name) {
        try {
            return Path.of(CommandLineTest.class.getResource(name).toURI()).toString();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void printsTheChainImpactThenNodesThenRoutesWithReasonsAndMissingData() {
        Result result = run("evaluate", CHAIN, "--rules", RULES, "--replay", RECORDING, "--at", AT);

        // Worked out by hand. The nearest fire detection is 0.03 degrees of latitude north of the orchard:
        // 0.03 x 111.195 = 3.3 km, which is also the nearest it comes to both of the orchard's routes.
        // The huller stands at the monitor that last read 154, and hives is 0.04 degrees (4.4 km) north
        // of it. Delays: 72 (the bee route's own estimate), + 0.75, + 2.
        String noAir = "missing: air quality (no air monitor within 10 km)";
        String noForecast = "missing: air quality forecast (no air-quality forecast within 10 km)";
        String smoke = "air quality AQI 154 (watch from 101); air quality forecast AQI 95 (watch from 90)";
        assertThat(result.out()).isEqualTo(String.join("\n",
                "IMPACT  3 of 5 nodes affected (1 disrupted, 2 delayed); 1 on watch; 3 with missing data;"
                        + " longest delay 74.75 h",
                "",
                "NODE     STATUS     DELAY    WHY",
                "bees     CLEAR      -        " + noAir + "; " + noForecast,
                "hives    WATCH      -        " + smoke,
                "orchard  DISRUPTED  72 h     fire proximity 3.3 km (disrupted within 5 km); route bees -> orchard disrupted; "
                        + noAir + "; " + noForecast,
                "huller   DELAYED    72.75 h  " + smoke
                        + "; route orchard -> huller disrupted; upstream orchard disrupted",
                "store    DELAYED    74.75 h  upstream huller delayed; " + noForecast,
                "",
                "ROUTE              STATUS     WHY",
                "bees -> orchard    DISRUPTED  route fire proximity 3.3 km (disrupted within 4 km)",
                "hives -> huller    CLEAR      -",
                "orchard -> huller  DISRUPTED  route fire proximity 3.3 km (disrupted within 4 km)",
                "huller -> store    CLEAR      -",
                ""));
        assertThat(result.err()).isEmpty();
        assertThat(result.exitCode()).isZero();
    }

    @Test
    void takesTheOptionsInAnyOrder() {
        Result result = run("evaluate", "--at", AT, "--replay", RECORDING, CHAIN, "--rules", RULES);

        assertThat(result).isEqualTo(run("evaluate", CHAIN, "--rules", RULES, "--replay", RECORDING, "--at", AT));
        assertThat(result.exitCode()).isZero();
    }

    @Test
    void showsWhatTheRecordingDoesNotCoverAsMissingAtEveryNodeAndRoute() {
        // Noon is less than a day into the recording, so the day of observations asked for starts before it.
        Result result = run("evaluate", CHAIN, "--rules", RULES, "--replay", RECORDING, "--at", "2024-07-25T12:00:00Z");

        assertThat(result.out()).startsWith("IMPACT  0 of 5 nodes affected (0 disrupted, 0 delayed); 2 on watch; 5 with missing data\n");
        String why = " were unavailable: the recording covers 2024-07-25T00:00:00Z to 2024-07-26T00:00:00Z, which is"
                + " not all of the time asked for (2024-07-24T12:00:00Z to 2024-07-25T12:00:00Z))";
        assertThat(result.out().lines().filter(line -> line.contains("missing: fire proximity (fire detections" + why)))
                .hasSize(5);
        assertThat(result.out().lines().filter(line -> line.contains("missing: route fire proximity (fire detections" + why)))
                .hasSize(4);
        assertThat(result.exitCode()).isZero();
    }

    @Test
    void evaluatesTheSampleChainAgainstTheParkFireRecording() {
        String samples = Path.of("..", "samples").toString();
        Result result = run("evaluate", samples + "/almond-chain.xml", "--rules", samples + "/rules.xml",
                "--replay", samples + "/recordings/park-fire-2024", "--at", "2024-07-25T12:00:00Z");

        // The distance was worked out from the recording by a separate script, not with SparkPoint.
        assertThat(result.out()).contains("orchard-chico  DELAYED  72 h     fire proximity 7.4 km (watch within 25 km); ");
        // Stockton's forecast, 2 km from the cold store, looked up in AirNow's file by a separate script.
        assertThat(result.out()).contains("; air quality forecast AQI 105 (watch from 101); upstream processor delayed");
        // The recording covers the whole chain.
        assertThat(result.out()).contains("; 0 with missing data; ").doesNotContain("missing: ");
        assertThat(result.exitCode()).isZero();
    }

    @ParameterizedTest
    @MethodSource("badArguments")
    void refusesBadArgumentsSayingWhatIsWrongAndHowToUseIt(List<String> args, String problem) {
        Result result = run(args.toArray(String[]::new));

        assertThat(result.err()).isEqualTo(problem + "\n"
                + "usage: evaluate <chain.xml> --rules <rules.xml> --replay <recording folder> --at <time>\n"
                + "       timeline <chain.xml> --rules <rules.xml> --replay <recording folder>\n"
                + "                --from <time> --to <time> --every <interval>\n"
                + "       record --fires <FIRMS file> [--fires <FIRMS file> ...] --air <AirNow folder>\n"
                + "              [--forecasts <AirNow forecast folder>]\n"
                + "              --area <south,west,north,east> --from <time> --to <time> --out <new folder>\n"
                + "       <time> is in UTC, such as 2024-07-25T19:00:00Z\n"
                + "       <interval> is in hours or minutes, such as 3h or 30m\n");
        assertThat(result.out()).isEmpty();
        assertThat(result.exitCode()).isEqualTo(2);
    }

    static Stream<Arguments> badArguments() {
        return Stream.of(
                arguments(List.of(), "no command given"),
                arguments(List.of("assess", "c.xml"), "unknown command \"assess\""),
                arguments(
                        List.of("evaluate", "--rules", "r.xml", "--replay", "rec", "--at", AT),
                        "the supply-chain file is missing"),
                arguments(List.of("evaluate", "c.xml", "--replay", "rec", "--at", AT), "--rules is missing"),
                arguments(List.of("evaluate", "c.xml", "--rules", "r.xml", "--at", AT), "--replay is missing"),
                arguments(List.of("evaluate", "c.xml", "--rules", "r.xml", "--replay", "rec"), "--at is missing"),
                arguments(List.of("evaluate", "c.xml", "--rules"), "--rules needs a value"),
                arguments(List.of("evaluate", "c.xml", "--rules", "--replay", "rec"), "--rules needs a value"),
                arguments(List.of("evaluate", "c.xml", "--rules", "a", "--rules", "b"), "--rules is given twice"),
                arguments(List.of("evaluate", "c.xml", "--fast"), "unknown option \"--fast\""),
                arguments(List.of("evaluate", "c.xml", "d.xml"), "unexpected argument \"d.xml\""),
                arguments(
                        List.of("evaluate", "c.xml", "--rules", "r.xml", "--replay", "rec", "--at", "yesterday"),
                        "--at must be a UTC time such as 2024-07-25T19:00:00Z, but was \"yesterday\""),
                arguments(
                        List.of("evaluate", "c.xml", "--rules", "r.xml", "--replay", "rec", "--at", "2024-07-25T19:00:00+02:00"),
                        "--at must be a UTC time such as 2024-07-25T19:00:00Z, but was \"2024-07-25T19:00:00+02:00\""),
                arguments(timeline(AT, AT), "--every is missing"),
                arguments(timeline(AT, "2024-07-25T23:59:59Z", "--every", "3h"), "--to cannot be before --from"),
                arguments(timeline(AT, AT, "--every", "3"), badInterval("3")),
                arguments(timeline(AT, AT, "--every", "0h"), badInterval("0h")),
                arguments(timeline(AT, AT, "--every", "-3h"), badInterval("-3h")),
                arguments(timeline(AT, AT, "--every", "1h30m"), badInterval("1h30m")),
                arguments(timeline(AT, AT, "--every", "99999999999999999999h"), badInterval("99999999999999999999h")));
    }

    private static List<String> timeline(String from, String to, String... more) {
        List<String> args = new ArrayList<>(
                List.of("timeline", "c.xml", "--rules", "r.xml", "--replay", "rec", "--from", from, "--to", to));
        args.addAll(List.of(more));
        return args;
    }

    private static String badInterval(String value) {
        return "--every must be whole hours or minutes such as 3h or 30m, but was \"" + value + "\"";
    }

    @Nested
    class UnusableFiles {

        @TempDir
        Path folder;

        private String write(String name, String content) throws IOException {
            return Files.writeString(folder.resolve(name), content).toString();
        }

        private void assertRefused(Result result, String... problems) {
            assertThat(result.err()).isEqualTo(String.join("\n", problems) + "\n");
            assertThat(result.out()).isEmpty();
            assertThat(result.exitCode()).isEqualTo(1);
        }

        @Test
        void namesEveryFileThatDoesNotExist() {
            String chain = folder.resolve("chain.xml").toString();
            String rules = folder.resolve("rules.xml").toString();
            String recording = folder.resolve("recording").toString();

            assertRefused(
                    run("evaluate", chain, "--rules", rules, "--replay", recording, "--at", AT),
                    chain + ": no such file",
                    rules + ": no such file",
                    recording + ": no such folder");
        }

        @Test
        void refusesATimelineOverThemToo() {
            assertRefused(
                    run("timeline", CHAIN, "--rules", "no-rules.xml", "--replay", RECORDING,
                            "--from", AT, "--to", AT, "--every", "3h"),
                    "no-rules.xml: no such file");
        }

        @Test
        void saysWhenAFolderIsGivenInPlaceOfAFile() {
            assertRefused(
                    run("evaluate", folder.toString(), "--rules", RULES, "--replay", RECORDING, "--at", AT),
                    folder + ": is a folder, not a file");
        }

        @Test
        void saysWhenAFileIsGivenInPlaceOfARecordingFolder() {
            assertRefused(
                    run("evaluate", CHAIN, "--rules", RULES, "--replay", RULES, "--at", AT),
                    RULES + ": is a file, not a recording folder");
        }

        @Test
        void saysWhenAFileOrRecordingIsNotReadableText() throws IOException {
            // The byte 0xFF never appears in UTF-8 text.
            byte[] notText = {'<', (byte) 0xFF};
            Path chain = Files.write(folder.resolve("chain.xml"), notText);
            Files.write(folder.resolve("recording.xml"), notText);
            Files.write(folder.resolve("fire-detections.csv"), notText);

            Result result = run("evaluate", chain.toString(), "--rules", RULES, "--replay", folder.toString(), "--at", AT);

            assertThat(result.err().lines()).satisfiesExactly(
                    line -> assertThat(line).startsWith(chain + ": line 1: "),
                    line -> assertThat(line).startsWith(folder + ": could not be read ("));
            assertThat(result.exitCode()).isEqualTo(1);
        }

        @Test
        void listsEveryProblemInEveryFileWithTheFileItIsIn() throws IOException {
            String chain = write("chain.xml", """
                    <supplyChain>
                        <nodes>
                            <node id="farm" name="Farm" type="farm" latitude="39.7" longitude="-121.8"/>
                        </nodes>
                        <routes>
                            <route from="farm" to="mill" transitHours="1"/>
                            <route from="farm" to="port" transitHours="1"/>
                        </routes>
                    </supplyChain>
                    """);
            String rules = write("rules.xml", Files.readString(Path.of(RULES)).replace("watchAqi=\"90\"", "watchAqi=\"-1\""));

            Result result = run("evaluate", chain, "--rules", rules, "--replay", folder.toString(), "--at", AT);

            assertThat(result.err().lines()).satisfiesExactly(
                    line -> assertThat(line).startsWith(chain + ": ").contains("mill"),
                    line -> assertThat(line).startsWith(chain + ": ").contains("port"),
                    line -> assertThat(line).startsWith(rules + ": airQualityForecast: ").contains("-1"),
                    line -> assertThat(line).isEqualTo(folder + ": recording.xml is missing"),
                    line -> assertThat(line).isEqualTo(folder + ": fire-detections.csv is missing"),
                    line -> assertThat(line).isEqualTo(folder + ": air-quality-readings.csv is missing"));
            assertThat(result.out()).isEmpty();
            assertThat(result.exitCode()).isEqualTo(1);
        }

        @Test
        void saysWhenTheAreaAroundTheChainCannotBeFetched() throws IOException {
            String chain = write("chain.xml", """
                    <supplyChain>
                        <nodes>
                            <node id="fiji" name="Fiji" type="port" latitude="-17.0" longitude="179.99"/>
                        </nodes>
                        <routes/>
                    </supplyChain>
                    """);

            Result result = run("evaluate", chain, "--rules", RULES, "--replay", RECORDING, "--at", AT);

            assertThat(result.err()).startsWith(chain + ": ").contains("180").hasLineCount(1);
            assertThat(result.out()).isEmpty();
            assertThat(result.exitCode()).isEqualTo(1);
        }
    }
}
