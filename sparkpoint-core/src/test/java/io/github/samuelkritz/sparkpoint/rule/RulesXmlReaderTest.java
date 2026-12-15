package io.github.samuelkritz.sparkpoint.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RulesXmlReaderTest {

    /** The defaults Sam chose on 2026-12-13, which samples/rules.xml must hold. */
    private static final RuleSet SAMS_DEFAULTS = new RuleSet(
            List.of(
                    new FireProximityRule(25.0, 5.0, Confidence.NOMINAL),
                    new AqiThresholdRule(101, 201, 50.0),
                    new AqiForecastRule(101, 100.0)),
            List.of(new RouteFireProximityRule(5.0, Confidence.NOMINAL)),
            new ObservationAgeLimits(24, 3));

    @Nested
    class AValidFile {

        @Test
        void becomesTheFourRulesWithTheirThresholdsAndTheAgeLimits() {
            RuleSet rules = read("""
                    <rules>
                        <fireProximity watchRadiusKm="30" disruptionRadiusKm="8" minimumConfidence="high"/>
                        <airQuality watchAqi="120" disruptionAqi="180" monitorRangeKm="40"/>
                        <airQualityForecast watchAqi="140" forecastRangeKm="90"/>
                        <routeFireProximity corridorKm="3" minimumConfidence="low"/>
                        <observationAge fireDetectionMaxAgeHours="12" airQualityMaxAgeHours="2"/>
                    </rules>
                    """);

            assertThat(rules.nodeRules())
                    .containsExactly(
                            new FireProximityRule(30.0, 8.0, Confidence.HIGH),
                            new AqiThresholdRule(120, 180, 40.0),
                            new AqiForecastRule(140, 90.0));
            assertThat(rules.routeRules()).containsExactly(new RouteFireProximityRule(3.0, Confidence.LOW));
            assertThat(rules.observationAgeLimits()).isEqualTo(new ObservationAgeLimits(12, 2));
        }

        @Test
        void mayListTheRulesInAnyOrderWithoutChangingTheResult() {
            RuleSet rules = read("""
                    <rules>
                        <routeFireProximity corridorKm="5" minimumConfidence="nominal"/>
                        <airQualityForecast watchAqi="101" forecastRangeKm="100"/>
                        <airQuality watchAqi="101" disruptionAqi="201" monitorRangeKm="50"/>
                        <fireProximity watchRadiusKm="25" disruptionRadiusKm="5" minimumConfidence="nominal"/>
                        <observationAge fireDetectionMaxAgeHours="24" airQualityMaxAgeHours="3"/>
                    </rules>
                    """);

            // Node rules always come out in the same order, so reasons are listed the same way for every file.
            assertThat(rules).isEqualTo(SAMS_DEFAULTS);
        }

        @ParameterizedTest
        @EnumSource(Confidence.class)
        void understandsEveryConfidence(Confidence confidence) {
            String word = confidence.name().toLowerCase(Locale.ROOT);

            RuleSet rules = read(withDefaultsExcept(
                    "<fireProximity watchRadiusKm=\"25\" disruptionRadiusKm=\"5\" minimumConfidence=\"" + word + "\"/>",
                    "<routeFireProximity corridorKm=\"5\" minimumConfidence=\"" + word + "\"/>"));

            assertThat(rules.nodeRules().get(0)).isEqualTo(new FireProximityRule(25.0, 5.0, confidence));
            assertThat(rules.routeRules()).containsExactly(new RouteFireProximityRule(5.0, confidence));
        }

        @Test
        void readsFractionsOfAKilometre() {
            RuleSet rules = read(withDefaultsExcept(
                    "<fireProximity watchRadiusKm=\"12.5\" disruptionRadiusKm=\".75\" minimumConfidence=\"nominal\"/>"));

            assertThat(rules.nodeRules().get(0)).isEqualTo(new FireProximityRule(12.5, 0.75, Confidence.NOMINAL));
        }

        @Test
        void ignoresSpacesAroundNumbers() {
            // The schema allows them for numbers, so the reader must too.
            RuleSet rules = read(withDefaultsExcept(
                    "<airQuality watchAqi=\" 120 \" disruptionAqi=\"180\" monitorRangeKm=\" 40 \"/>"));

            assertThat(rules.nodeRules().get(1)).isEqualTo(new AqiThresholdRule(120, 180, 40.0));
        }

        @Test
        void theSampleRulesFileHoldsSamsDefaults() throws IOException {
            // Tests run with the module directory as the working directory; the sample lives at the repo root.
            Path sample = Path.of("..", "samples", "rules.xml");

            RuleSet rules;
            try (InputStream in = Files.newInputStream(sample)) {
                rules = RulesXmlReader.read(in);
            }

            assertThat(rules).isEqualTo(SAMS_DEFAULTS);
        }
    }

    @Nested
    class AFileWithTheWrongShape {

        @Test
        void reportsAMissingRuleSoThatNoCheckIsSilentlySwitchedOff() {
            List<String> problems = problemsIn("""
                    <rules>
                        <fireProximity watchRadiusKm="25" disruptionRadiusKm="5" minimumConfidence="nominal"/>
                        <airQuality watchAqi="101" disruptionAqi="201" monitorRangeKm="50"/>
                        <routeFireProximity corridorKm="5" minimumConfidence="nominal"/>
                        <observationAge fireDetectionMaxAgeHours="24" airQualityMaxAgeHours="3"/>
                    </rules>
                    """);

            assertThat(problems).singleElement().asString().startsWith("line 6: ").contains("airQualityForecast");
        }

        @Test
        void reportsMissingAgeLimitsSoOldObservationsAreNeverSilentlyUsed() {
            List<String> problems = problemsIn("""
                    <rules>
                        <fireProximity watchRadiusKm="25" disruptionRadiusKm="5" minimumConfidence="nominal"/>
                        <airQuality watchAqi="101" disruptionAqi="201" monitorRangeKm="50"/>
                        <airQualityForecast watchAqi="101" forecastRangeKm="100"/>
                        <routeFireProximity corridorKm="5" minimumConfidence="nominal"/>
                    </rules>
                    """);

            assertThat(problems).singleElement().asString().startsWith("line 6: ").contains("observationAge");
        }

        @Test
        void reportsAMissingAgeLimit() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<observationAge fireDetectionMaxAgeHours=\"24\"/>"));

            assertThat(problems)
                    .singleElement().asString().startsWith("line 6: ").contains("'airQualityMaxAgeHours'");
        }

        @Test
        void reportsAnAgeLimitThatIsNotAWholeNumberOfHours() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<observationAge fireDetectionMaxAgeHours=\"24\" airQualityMaxAgeHours=\"1.5\"/>"));

            assertThat(problems).anyMatch(problem -> problem.startsWith("line 6: ") && problem.contains("'1.5'"));
        }

        @Test
        void reportsAMissingThreshold() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<airQuality watchAqi=\"101\" monitorRangeKm=\"50\"/>"));

            assertThat(problems).singleElement().asString().startsWith("line 3: ").contains("'disruptionAqi'");
        }

        @Test
        void reportsARuleGivenTwice() {
            List<String> problems = problemsIn("""
                    <rules>
                        <fireProximity watchRadiusKm="25" disruptionRadiusKm="5" minimumConfidence="nominal"/>
                        <airQuality watchAqi="101" disruptionAqi="201" monitorRangeKm="50"/>
                        <airQualityForecast watchAqi="101" forecastRangeKm="100"/>
                        <routeFireProximity corridorKm="5" minimumConfidence="nominal"/>
                        <fireProximity watchRadiusKm="50" disruptionRadiusKm="10" minimumConfidence="nominal"/>
                        <observationAge fireDetectionMaxAgeHours="24" airQualityMaxAgeHours="3"/>
                    </rules>
                    """);

            assertThat(problems).singleElement().asString().startsWith("line 6: ").contains("fireProximity");
        }

        @Test
        void reportsAnAqiThatIsNotAWholeNumber() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<airQuality watchAqi=\"101.5\" disruptionAqi=\"201\" monitorRangeKm=\"50\"/>"));

            assertThat(problems).anyMatch(problem -> problem.startsWith("line 3: ") && problem.contains("'101.5'"));
        }

        @Test
        void reportsADistanceThatIsNotANumber() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<routeFireProximity corridorKm=\"far\" minimumConfidence=\"nominal\"/>"));

            assertThat(problems).anyMatch(problem -> problem.startsWith("line 5: ") && problem.contains("'far'"));
        }

        @Test
        void reportsADistanceOfNotANumberEvenThoughJavaCouldParseIt() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<airQualityForecast watchAqi=\"101\" forecastRangeKm=\"NaN\"/>"));

            assertThat(problems).anyMatch(problem -> problem.startsWith("line 4: ") && problem.contains("'NaN'"));
        }

        @Test
        void reportsAnUnknownConfidence() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<fireProximity watchRadiusKm=\"25\" disruptionRadiusKm=\"5\" minimumConfidence=\"medium\"/>"));

            assertThat(problems).anyMatch(problem -> problem.startsWith("line 2: ") && problem.contains("'medium'"));
        }

        @Test
        void reportsAnUnknownRule() {
            List<String> problems = problemsIn("""
                    <rules>
                        <fireProximity watchRadiusKm="25" disruptionRadiusKm="5" minimumConfidence="nominal"/>
                        <airQuality watchAqi="101" disruptionAqi="201" monitorRangeKm="50"/>
                        <airQualityForecast watchAqi="101" forecastRangeKm="100"/>
                        <routeFireProximity corridorKm="5" minimumConfidence="nominal"/>
                        <earthquake magnitude="6"/>
                        <observationAge fireDetectionMaxAgeHours="24" airQualityMaxAgeHours="3"/>
                    </rules>
                    """);

            assertThat(problems).singleElement().asString().startsWith("line 6: ").contains("earthquake");
        }

        @Test
        void reportsASupplyChainFileGivenByMistake() {
            List<String> problems = problemsIn("<supplyChain/>");

            assertThat(problems).singleElement().asString().startsWith("line 1: ").contains("supplyChain");
        }

        @Test
        void reportsProblemsOnDifferentLinesTogether() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<fireProximity watchRadiusKm=\"25\" disruptionRadiusKm=\"5\"/>",
                    "<routeFireProximity minimumConfidence=\"nominal\"/>"));

            assertThat(problems)
                    .hasSize(2)
                    .anyMatch(problem -> problem.startsWith("line 2: ") && problem.contains("'minimumConfidence'"))
                    .anyMatch(problem -> problem.startsWith("line 5: ") && problem.contains("'corridorKm'"));
        }

        @Test
        void reportsXmlThatIsNotWellFormed() {
            List<String> problems = problemsIn("""
                    <rules>
                        <fireProximity watchRadiusKm="25"
                    </rules>
                    """);

            assertThat(problems).singleElement().asString().startsWith("line 3: ");
        }
    }

    @Nested
    class AFileWithImpossibleThresholds {

        @Test
        void reportsAWatchRadiusInsideTheDisruptionRadius() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<fireProximity watchRadiusKm=\"5\" disruptionRadiusKm=\"25\" minimumConfidence=\"nominal\"/>"));

            assertThat(problems)
                    .containsExactly(
                            "fireProximity: the watch radius (5.0 km) cannot be smaller than the disruption radius (25.0 km)");
        }

        @Test
        void reportsADistanceOfZero() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<routeFireProximity corridorKm=\"0\" minimumConfidence=\"nominal\"/>"));

            assertThat(problems)
                    .containsExactly("routeFireProximity: the corridor must be a positive number of kilometres, but was 0.0");
        }

        @Test
        void reportsANegativeAqi() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<airQualityForecast watchAqi=\"-1\" forecastRangeKm=\"100\"/>"));

            assertThat(problems)
                    .containsExactly("airQualityForecast: an AQI level cannot be negative, but the watch level was -1");
        }

        @Test
        void reportsAnAgeLimitOfZero() {
            List<String> problems = problemsIn(withDefaultsExcept(
                    "<observationAge fireDetectionMaxAgeHours=\"0\" airQualityMaxAgeHours=\"3\"/>"));

            assertThat(problems)
                    .containsExactly("observationAge: the fire detection age limit must be at least 1 hour, but was 0");
        }

        @Test
        void reportsEveryImpossibleRuleTogetherInTheOrderTheRulesAreListedInTheDesign() {
            // Written in the reverse of that order, to show the report does not follow the file.
            List<String> problems = problemsIn("""
                    <rules>
                        <observationAge fireDetectionMaxAgeHours="24" airQualityMaxAgeHours="0"/>
                        <routeFireProximity corridorKm="-2" minimumConfidence="nominal"/>
                        <airQualityForecast watchAqi="101" forecastRangeKm="0"/>
                        <airQuality watchAqi="201" disruptionAqi="101" monitorRangeKm="50"/>
                        <fireProximity watchRadiusKm="5" disruptionRadiusKm="25" minimumConfidence="nominal"/>
                    </rules>
                    """);

            assertThat(problems)
                    .containsExactly(
                            "fireProximity: the watch radius (5.0 km) cannot be smaller than the disruption radius (25.0 km)",
                            "airQuality: the watch level (AQI 201) cannot be above the disruption level (AQI 101)",
                            "airQualityForecast: the forecast range must be a positive number of kilometres, but was 0.0",
                            "routeFireProximity: the corridor must be a positive number of kilometres, but was -2.0",
                            "observationAge: the air-quality age limit must be at least 1 hour, but was 0");
        }
    }

    @Nested
    class Safety {

        @Test
        void refusesDocumentTypeDeclarationsSoAFileCannotPullInOtherFiles() {
            List<String> problems = problemsIn("""
                    <?xml version="1.0"?>
                    <!DOCTYPE rules [ <!ENTITY secret SYSTEM "file:///etc/passwd"> ]>
                    <rules>&secret;</rules>
                    """);

            assertThat(problems).singleElement().asString().containsIgnoringCase("DOCTYPE");
        }

        @Test
        void passesOnAFailureToReadTheStream() {
            InputStream broken = new InputStream() {
                @Override
                public int read() throws IOException {
                    throw new IOException("disk on fire");
                }
            };

            assertThatThrownBy(() -> RulesXmlReader.read(broken))
                    .isInstanceOf(UncheckedIOException.class)
                    .hasRootCauseMessage("disk on fire");
        }

        @Test
        void rejectsANullStream() {
            assertThatNullPointerException().isThrownBy(() -> RulesXmlReader.read(null));
        }
    }

    /**
     * A complete file with Sam's defaults, one rule per line from line 2, where each replacement takes
     * the place of the default line for the same rule. Line 2 is fireProximity, 3 airQuality, 4
     * airQualityForecast, 5 routeFireProximity, 6 observationAge.
     */
    private static String withDefaultsExcept(String... replacements) {
        String[] lines = {
            "<fireProximity watchRadiusKm=\"25\" disruptionRadiusKm=\"5\" minimumConfidence=\"nominal\"/>",
            "<airQuality watchAqi=\"101\" disruptionAqi=\"201\" monitorRangeKm=\"50\"/>",
            "<airQualityForecast watchAqi=\"101\" forecastRangeKm=\"100\"/>",
            "<routeFireProximity corridorKm=\"5\" minimumConfidence=\"nominal\"/>",
            "<observationAge fireDetectionMaxAgeHours=\"24\" airQualityMaxAgeHours=\"3\"/>",
        };
        for (String replacement : replacements) {
            String element = replacement.substring(1, replacement.indexOf(' '));
            boolean replaced = false;
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].startsWith("<" + element + " ")) {
                    lines[i] = replacement;
                    replaced = true;
                }
            }
            assertThat(replaced).as("no default line for <%s>", element).isTrue();
        }
        return "<rules>\n    " + String.join("\n    ", lines) + "\n</rules>\n";
    }

    private static RuleSet read(String xml) {
        return RulesXmlReader.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<String> problemsIn(String xml) {
        InvalidRulesException thrown = catchThrowableOfType(InvalidRulesException.class, () -> read(xml));
        assertThat(thrown).as("expected the file to be rejected").isNotNull();
        return thrown.problems();
    }
}
