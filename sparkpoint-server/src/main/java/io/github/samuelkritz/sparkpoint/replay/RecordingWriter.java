package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.Observation;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Writes a recording to a folder in the format {@link RecordingReader} reads. */
public final class RecordingWriter {

    private RecordingWriter() {}

    /**
     * Creates the folder and writes the recording's files into it. The manifest
     * is written last, so a folder left half written by a failure has none and cannot be read.
     *
     * @throws UncheckedIOException if the folder or a file cannot be written
     */
    public static void write(Recording recording, Path folder) {
        try {
            Files.createDirectories(folder);
            writeLines(folder.resolve(RecordingReader.FIRE_DETECTIONS), RecordingReader.FIRE_HEADER,
                    recording.fireDetections().stream().map(RecordingWriter::line));
            writeLines(folder.resolve(RecordingReader.AIR_QUALITY_READINGS), RecordingReader.AIR_QUALITY_HEADER,
                    recording.airQualityReadings().stream().map(RecordingWriter::line));
            if (recording.forecastsRecorded()) {
                writeLines(folder.resolve(RecordingReader.FORECASTS), RecordingReader.FORECAST_HEADER,
                        recording.forecasts().stream().map(RecordingWriter::line));
            }
            Files.writeString(folder.resolve(RecordingReader.MANIFEST), manifest(recording));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** With line feeds on every system, so the same recording is the same bytes everywhere. */
    private static void writeLines(Path file, String header, Stream<String> rows) throws IOException {
        List<String> lines = Stream.concat(Stream.of(header), rows).toList();
        Files.writeString(file, String.join("\n", lines) + "\n");
    }

    private static String line(FireDetection fire) {
        return timeAndPlace(fire) + "," + fire.confidence().name().toLowerCase(Locale.ROOT);
    }

    private static String line(AirQualityReading reading) {
        return timeAndPlace(reading) + "," + reading.aqi() + "," + reading.kind().name().toLowerCase(Locale.ROOT);
    }

    private static String line(IssuedForecast issued) {
        return issued.issued() + "," + timeAndPlace(issued.forecast()) + "," + issued.forecast().aqi();
    }

    private static String timeAndPlace(Observation observation) {
        return observation.time() + "," + observation.location().latitude() + "," + observation.location().longitude();
    }

    private static String manifest(Recording recording) {
        BoundingBox area = recording.area();
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <recording forecasts="%s">
                    <area south="%s" west="%s" north="%s" east="%s"/>
                    <span from="%s" to="%s"/>
                </recording>
                """.formatted(
                recording.forecastsRecorded() ? "recorded" : "notRecorded",
                degrees(area.south()), degrees(area.west()), degrees(area.north()), degrees(area.east()),
                recording.from(), recording.to());
    }

    /** Without an exponent, which the schema does not allow. */
    private static String degrees(double value) {
        return BigDecimal.valueOf(value).toPlainString();
    }
}
