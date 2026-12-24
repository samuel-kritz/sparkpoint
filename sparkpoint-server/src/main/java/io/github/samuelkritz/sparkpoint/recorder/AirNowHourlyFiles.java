package io.github.samuelkritz.sparkpoint.recorder;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.recorder.BulkCsv.Row;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.stream.Stream;

/** Reads measured air quality from a folder of AirNow {@code HourlyAQObs} files, one file per UTC hour. */
final class AirNowHourlyFiles {

    private static final DateTimeFormatter FILE_NAME =
            DateTimeFormatter.ofPattern("'HourlyAQObs_'yyyyMMddHH'.dat'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter VALID_TIME = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm");
    private static final List<String> AQI_COLUMNS = List.of("OZONE_AQI", "PM10_AQI", "PM25_AQI", "NO2_AQI");
    private static final List<String> COLUMNS =
            Stream.concat(Stream.of("Latitude", "Longitude", "ValidDate", "ValidTime"), AQI_COLUMNS.stream()).toList();

    private AirNowHourlyFiles() {}

    /**
     * One reading per monitor per hour, the highest AQI across its pollutants, for the monitors inside
     * the area, in time order. A file has one line per monitor; a monitor that reported no AQI has no
     * reading. Every hour of the span must have its file, or a gap in the files would look like
     * monitors that stopped reporting.
     */
    static List<AirQualityReading> read(
            Path folder, BoundingBox area, Instant from, Instant to, List<String> problems) {
        List<AirQualityReading> readings = new ArrayList<>();
        Instant firstHour = from.truncatedTo(ChronoUnit.HOURS);
        if (firstHour.isBefore(from)) {
            firstHour = firstHour.plus(1, ChronoUnit.HOURS);
        }
        for (Instant hour = firstHour; !hour.isAfter(to); hour = hour.plus(1, ChronoUnit.HOURS)) {
            Path file = folder.resolve(FILE_NAME.format(hour));
            Instant expected = hour;
            BulkCsv.read(file, COLUMNS, problems, row -> {
                if (!time(row).equals(expected)) {
                    throw new IllegalArgumentException("the reading is for " + time(row) + ", not the hour in the file's name");
                }
                OptionalInt highest = highestAqi(row);
                if (highest.isEmpty()) {
                    return;
                }
                GeoPoint monitor = new GeoPoint(row.number("Latitude"), row.number("Longitude"));
                if (area.contains(monitor)) {
                    readings.add(new AirQualityReading(monitor, expected, highest.getAsInt(), Kind.OBSERVED));
                }
            });
        }
        return readings;
    }

    private static Instant time(Row row) {
        String value = row.get("ValidDate") + " " + row.get("ValidTime");
        try {
            return LocalDateTime.parse(value, VALID_TIME).toInstant(ZoneOffset.UTC);
        } catch (DateTimeException notATime) {
            throw new IllegalArgumentException(
                    "ValidDate and ValidTime must be a time such as 07/25/2024 19:00, but were \"" + value + "\"");
        }
    }

    private static OptionalInt highestAqi(Row row) {
        OptionalInt highest = OptionalInt.empty();
        for (String column : AQI_COLUMNS) {
            String value = row.get(column);
            if (value.isEmpty()) {
                continue;
            }
            int aqi;
            try {
                aqi = Integer.parseInt(value);
            } catch (NumberFormatException notAWholeNumber) {
                throw new IllegalArgumentException(column + " must be a whole number, but was \"" + value + "\"");
            }
            highest = OptionalInt.of(highest.isPresent() ? Math.max(highest.getAsInt(), aqi) : aqi);
        }
        return highest;
    }
}
