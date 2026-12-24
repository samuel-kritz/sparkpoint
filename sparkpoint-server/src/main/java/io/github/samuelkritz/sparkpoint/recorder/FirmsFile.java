package io.github.samuelkritz.sparkpoint.recorder;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.recorder.BulkCsv.Row;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/** Reads fire detections from a FIRMS yearly VIIRS file, one file per satellite. */
final class FirmsFile {

    private static final List<String> COLUMNS =
            List.of("latitude", "longitude", "acq_date", "acq_time", "confidence", "type");
    /** Other types are volcanoes, other static sources on land, and offshore sources. */
    private static final String VEGETATION_FIRE = "0";

    private FirmsFile() {}

    /**
     * The vegetation fires inside the area and span, in the file's order. The file must reach from the
     * span's first day to its last, or the days it lacks would look free of fire.
     */
    static List<FireDetection> read(
            Path file, BoundingBox area, Instant from, Instant to, List<String> problems) {
        List<FireDetection> fires = new ArrayList<>();
        List<LocalDate> firstAndLast = new ArrayList<>();
        int problemsBefore = problems.size();
        BulkCsv.read(file, COLUMNS, problems, row -> {
            LocalDate date = date(row);
            if (firstAndLast.isEmpty()) {
                firstAndLast.addAll(List.of(date, date));
            } else if (date.isBefore(firstAndLast.getFirst())) {
                firstAndLast.set(0, date);
            } else if (date.isAfter(firstAndLast.getLast())) {
                firstAndLast.set(1, date);
            }
            FireDetection fire = new FireDetection(
                    new GeoPoint(row.number("latitude"), row.number("longitude")),
                    date.atTime(time(row)).toInstant(ZoneOffset.UTC),
                    confidence(row));
            if (row.get("type").equals(VEGETATION_FIRE)
                    && area.contains(fire.location())
                    && !fire.time().isBefore(from)
                    && !fire.time().isAfter(to)) {
                fires.add(fire);
            }
        });
        if (problems.size() > problemsBefore) {
            return List.of();
        }
        if (firstAndLast.isEmpty()) {
            problems.add(file + ": has no detections");
        } else if (firstAndLast.getFirst().isAfter(from.atZone(ZoneOffset.UTC).toLocalDate())
                || firstAndLast.getLast().isBefore(to.atZone(ZoneOffset.UTC).toLocalDate())) {
            problems.add(file + ": has detections from " + firstAndLast.getFirst() + " to " + firstAndLast.getLast()
                    + ", which is not all of the time to record");
        }
        return fires;
    }

    private static LocalDate date(Row row) {
        try {
            return LocalDate.parse(row.get("acq_date"));
        } catch (DateTimeException notADate) {
            throw new IllegalArgumentException(
                    "acq_date must be a date such as 2024-07-25, but was \"" + row.get("acq_date") + "\"");
        }
    }

    /** The UTC time, written HHMM. Some products leave out leading zeros, so 34 is 00:34. */
    private static LocalTime time(Row row) {
        String value = row.get("acq_time");
        try {
            int hoursAndMinutes = Integer.parseInt(value);
            return LocalTime.of(hoursAndMinutes / 100, hoursAndMinutes % 100);
        } catch (NumberFormatException | DateTimeException notATime) {
            throw new IllegalArgumentException("acq_time must be a time such as 0942, but was \"" + value + "\"");
        }
    }

    private static Confidence confidence(Row row) {
        return switch (row.get("confidence")) {
            case "l", "low" -> Confidence.LOW;
            case "n", "nominal" -> Confidence.NOMINAL;
            case "h", "high" -> Confidence.HIGH;
            default -> throw new IllegalArgumentException(
                    "confidence must be l, n or h, or low, nominal or high, but was \"" + row.get("confidence") + "\"");
        };
    }
}
