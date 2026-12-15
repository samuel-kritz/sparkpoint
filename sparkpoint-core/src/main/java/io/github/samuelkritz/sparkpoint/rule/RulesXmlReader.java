package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.xml.SchemaCheckedXml;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import javax.xml.validation.Schema;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Reads the rule thresholds and observation age limits from the XML format defined by {@code rules.xsd}.
 *
 * <p>Checking happens in two stages, as for the supply-chain file. The schema checks the shape of
 * the file and reports problems with line numbers. If the shape is right, each rule's constructor
 * checks that its thresholds are possible; the reader collects what they reject, prefixed with the
 * element it came from. Either way the caller gets one {@link InvalidRulesException} listing every
 * problem found at that stage.
 */
public final class RulesXmlReader {

    /** Compiled once; a {@link Schema} is immutable and safe to share between threads. */
    private static final Schema SCHEMA = SchemaCheckedXml.schema(RulesXmlReader.class, "rules.xsd");

    private RulesXmlReader() {}

    /**
     * Reads a rules file. The caller opens and closes the stream.
     *
     * @throws InvalidRulesException if the content is not well-formed XML, does not match the schema,
     *     or sets impossible thresholds
     * @throws UncheckedIOException if the stream cannot be read
     */
    public static RuleSet read(InputStream xml) {
        Document document = SchemaCheckedXml.parse(xml, SCHEMA, InvalidRulesException::new);
        Builder builder = new Builder(document);

        // The schema guarantees each element exactly once, with every attribute present and well-typed.
        NodeRule fire = builder.build("fireProximity", rule -> new FireProximityRule(
                kilometres(rule, "watchRadiusKm"),
                kilometres(rule, "disruptionRadiusKm"),
                confidence(rule, "minimumConfidence")));
        NodeRule airQuality = builder.build("airQuality", rule -> new AqiThresholdRule(
                aqi(rule, "watchAqi"), aqi(rule, "disruptionAqi"), kilometres(rule, "monitorRangeKm")));
        NodeRule forecast = builder.build("airQualityForecast", rule -> new AqiForecastRule(
                aqi(rule, "watchAqi"), kilometres(rule, "forecastRangeKm")));
        RouteRule route = builder.build("routeFireProximity", rule -> new RouteFireProximityRule(
                kilometres(rule, "corridorKm"), confidence(rule, "minimumConfidence")));
        ObservationAgeLimits ageLimits = builder.build("observationAge", limits -> new ObservationAgeLimits(
                hours(limits, "fireDetectionMaxAgeHours"), hours(limits, "airQualityMaxAgeHours")));

        if (!builder.problems.isEmpty()) {
            throw new InvalidRulesException(builder.problems);
        }
        return new RuleSet(List.of(fire, airQuality, forecast), List.of(route), ageLimits);
    }

    // Attribute values come back from the DOM unnormalised, but the schema accepted surrounding
    // spaces for numbers, so strip them before parsing.

    private static double kilometres(Element rule, String attribute) {
        return Double.parseDouble(rule.getAttribute(attribute).strip());
    }

    private static int aqi(Element rule, String attribute) {
        return Integer.parseInt(rule.getAttribute(attribute).strip());
    }

    private static int hours(Element limits, String attribute) {
        return Integer.parseInt(limits.getAttribute(attribute).strip());
    }

    private static Confidence confidence(Element rule, String attribute) {
        return Confidence.valueOf(rule.getAttribute(attribute).toUpperCase(Locale.ROOT));
    }

    /** Builds each rule, keeping what its constructor rejects so that all are reported together. */
    private static final class Builder {

        private final Document document;
        private final List<String> problems = new ArrayList<>();

        Builder(Document document) {
            this.document = document;
        }

        /** The rule, or null if its thresholds were rejected; then {@link #problems} says why. */
        <R> R build(String elementName, Function<Element, R> constructor) {
            Element element = (Element) document.getElementsByTagName(elementName).item(0);
            try {
                return constructor.apply(element);
            } catch (IllegalArgumentException impossible) {
                // Also catches NumberFormatException, but the schema has already checked every number.
                problems.add(elementName + ": " + impossible.getMessage());
                return null;
            }
        }
    }
}
