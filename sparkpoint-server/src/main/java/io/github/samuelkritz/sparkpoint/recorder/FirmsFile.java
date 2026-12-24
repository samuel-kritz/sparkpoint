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
import java.util.Set;
import java.util.TreeSet;

/** Reads fire detections from a FIRMS yearly VIIRS file, one file per satellite. */
final class FirmsFile {

    private static final List<String> COLUMNS =
            List.of("latitude", "longitude", "acq_date", "acq_time", "confidence", "type");
    /** Other types are volcanoes, other static sources on land, and offshore sources. */
    private static final String VEGETATION_FIRE = "0";

    private FirmsFile() {}

    /**
     * The detections of vegetation fires inside the area and span, in the file's order. The file must reach from the
     * span's first day to its last, or the days it lacks would look free of fire.
     *
     * @param daysSeen every day with a detection of any type, anywhere in the file, is added to this
     */
    static List<FireDetection> read(
            Path file, BoundingBox area, Instant from, Instant to, Set<LocalDate> daysSeen, List<String> problems) {
        List<FireDetection> fires = new ArrayList<>();
        TreeSet<LocalDate> dates = new TreeSet<>();
        int problemsBefore = problems.size();
        BulkCsv.read(file, COLUMNS, problems, row -> {
            LocalDate date = date(row);
            dates.add(date);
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
        // A file without rows is already a problem, so there is at least one date.
        if (dates.getFirst().isAfter(from.atZone(ZoneOffset.UTC).toLocalDate())
                || dates.getLast().isBefore(to.atZone(ZoneOffset.UTC).toLocalDate())) {
            problems.add(file + ": has detections from " + dates.getFirst() + " to " + dates.getLast()
                    + ", which is not all of the time to record");
        }
        daysSeen.addAll(dates);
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
