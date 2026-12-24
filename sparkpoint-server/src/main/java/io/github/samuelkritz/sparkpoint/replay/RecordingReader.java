package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.xml.SchemaCheckedXml;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import javax.xml.validation.Schema;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Reads a recording from a folder in SparkPoint's own format: a manifest, {@code recording.xml}, checked
 * against {@code recording.xsd}, and the CSV files {@code fire-detections.csv},
 * {@code air-quality-readings.csv} and, if forecasts were recorded, {@code air-quality-forecasts.csv}.
 *
 * <p>The CSV files are SparkPoint's own, so they are read strictly: the exact header line, the values
 * in that order, separated by commas with no quoting, and times in UTC ending in {@code Z}. Every
 * problem found is collected, each with its file and line, and thrown together as one
 * {@link InvalidRecordingException}. Only when the files themselves are well formed is the recording
 * checked as a whole (every observation inside its area and span).
 */
public final class RecordingReader {

    static final String MANIFEST = "recording.xml";
    static final String FIRE_DETECTIONS = "fire-detections.csv";
    static final String AIR_QUALITY_READINGS = "air-quality-readings.csv";
    static final String FORECASTS = "air-quality-forecasts.csv";
    static final String FIRE_HEADER = "time,latitude,longitude,confidence";
    static final String AIR_QUALITY_HEADER = "time,latitude,longitude,aqi,kind";
    static final String FORECAST_HEADER = "issued,time,latitude,longitude,aqi";

    /** Compiled once; a {@link Schema} is immutable and safe to share between threads. */
    private static final Schema SCHEMA = SchemaCheckedXml.schema(RecordingReader.class, "recording.xsd");

    private RecordingReader() {}

    /**
     * @throws InvalidRecordingException if a file is missing or not in the format, or an observation
     *     is outside the recording's area or span
     * @throws UncheckedIOException if a file exists but cannot be read
     */
    public static Recording read(Path folder) {
        Objects.requireNonNull(folder, "folder");
        List<String> problems = new ArrayList<>();
        Manifest manifest = readManifest(folder.resolve(MANIFEST), problems);
        List<FireDetection> fires = readCsv(folder.resolve(FIRE_DETECTIONS), FIRE_HEADER, problems, values ->
                new FireDetection(point(values[1], values[2]), time("time", values[0]), confidence(values[3])));
        List<AirQualityReading> readings = readCsv(folder.resolve(AIR_QUALITY_READINGS), AIR_QUALITY_HEADER, problems, values ->
                new AirQualityReading(point(values[1], values[2]), time("time", values[0]), aqi(values[3]), kind(values[4])));
        List<IssuedForecast> forecasts = readForecasts(folder.resolve(FORECASTS), manifest, problems);
        if (!problems.isEmpty()) {
            throw new InvalidRecordingException(problems);
        }
        try {
            return new Recording(manifest.area, manifest.from, manifest.to, manifest.forecastsRecorded, fires, readings, forecasts);
        } catch (IllegalArgumentException outside) {
            throw new InvalidRecordingException(List.of(outside.getMessage()));
        }
    }

    private record Manifest(BoundingBox area, Instant from, Instant to, boolean forecastsRecorded) {}

    private static Manifest readManifest(Path file, List<String> problems) {
        if (!Files.isRegularFile(file)) {
            problems.add(MANIFEST + " is missing");
            return null;
        }
        Document document;
        try (InputStream xml = Files.newInputStream(file)) {
            document = SchemaCheckedXml.parse(xml, SCHEMA, InvalidRecordingException::new);
        } catch (InvalidRecordingException invalid) {
            invalid.problems().forEach(problem -> problems.add(MANIFEST + " " + problem));
            return null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // The schema guarantees both elements, every attribute, plain decimals and UTC times.
        Element root = document.getDocumentElement();
        Element area = (Element) root.getElementsByTagName("area").item(0);
        Element span = (Element) root.getElementsByTagName("span").item(0);
        try {
            return new Manifest(
                    new BoundingBox(degrees(area, "south"), degrees(area, "west"), degrees(area, "north"), degrees(area, "east")),
                    Instant.parse(span.getAttribute("from").strip()),
                    Instant.parse(span.getAttribute("to").strip()),
                    root.getAttribute("forecasts").equals("recorded"));
        } catch (IllegalArgumentException | DateTimeException impossible) {
            // An impossible area, or a time the schema accepts but Java cannot read (a year past 9999
            // written without a plus sign).
            problems.add(MANIFEST + ": " + impossible.getMessage());
            return null;
        }
    }

    /** A file that is there although the manifest says there are no forecasts is read too, so that it is refused. */
    private static List<IssuedForecast> readForecasts(Path file, Manifest manifest, List<String> problems) {
        boolean expected = manifest != null && manifest.forecastsRecorded;
        if (!expected && !Files.exists(file)) {
            return List.of();
        }
        return readCsv(file, FORECAST_HEADER, problems, values -> new IssuedForecast(
                time("issued", values[0]),
                new AirQualityReading(point(values[2], values[3]), time("time", values[1]), aqi(values[4]), Kind.FORECAST)));
    }

    private static double degrees(Element element, String attribute) {
        return Double.parseDouble(element.getAttribute(attribute).strip());
    }

    private static <T> List<T> readCsv(Path file, String header, List<String> problems, Function<String[], T> row) {
        String name = file.getFileName().toString();
        if (!Files.isRegularFile(file)) {
            problems.add(name + " is missing");
            return List.of();
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (lines.isEmpty()) {
            problems.add(name + " is empty: it needs the header \"" + header + "\"");
            return List.of();
        }
        if (!lines.getFirst().equals(header)) {
            problems.add(name + " line 1: the header must be \"" + header + "\", but was \"" + lines.getFirst() + "\"");
            return List.of();
        }
        int columns = header.split(",").length;
        List<T> rows = new ArrayList<>();
        for (int index = 1; index < lines.size(); index++) {
            String where = name + " line " + (index + 1) + ": ";
            String line = lines.get(index);
            if (line.isBlank()) {
                problems.add(where + "is blank");
                continue;
            }
            // -1 keeps trailing empty values, so a missing last value is counted as one.
            String[] values = line.split(",", -1);
            if (values.length != columns) {
                problems.add(where + "expected " + columns + " values (" + header + "), but found " + values.length);
                continue;
            }
            try {
                rows.add(row.apply(values));
            } catch (IllegalArgumentException bad) {
                problems.add(where + bad.getMessage());
            }
        }
        return rows;
    }

    private static Instant time(String name, String value) {
        try {
            if (value.endsWith("Z")) {
                return Instant.parse(value);
            }
        } catch (DateTimeParseException notATime) {
            // Reported below, the same as a time that is not in UTC.
        }
        throw new IllegalArgumentException(name + " must be a UTC time such as 2024-07-25T09:42:00Z, but was \"" + value + "\"");
    }

    private static GeoPoint point(String latitude, String longitude) {
        return new GeoPoint(number("latitude", latitude), number("longitude", longitude));
    }

    private static double number(String name, String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException notANumber) {
            throw new IllegalArgumentException(name + " must be a number, but was \"" + value + "\"");
        }
    }

    private static int aqi(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException notAWholeNumber) {
            throw new IllegalArgumentException("aqi must be a whole number, but was \"" + value + "\"");
        }
    }

    private static Confidence confidence(String value) {
        return switch (value) {
            case "low" -> Confidence.LOW;
            case "nominal" -> Confidence.NOMINAL;
            case "high" -> Confidence.HIGH;
            default -> throw new IllegalArgumentException(
                    "confidence must be low, nominal or high, but was \"" + value + "\"");
        };
    }

    private static Kind kind(String value) {
        if (value.equals("observed")) {
            return Kind.OBSERVED;
        }
        throw new IllegalArgumentException("kind must be observed, but was \"" + value + "\"; forecasts go in " + FORECASTS);
    }
}
