package io.github.samuelkritz.sparkpoint.recorder;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.replay.IssuedForecast;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads forecasts from a folder of AirNow {@code reportingarea.dat} files, one per day, each renamed to
 * {@code reportingarea_YYYYMMDD.dat}. A daily file is the last one AirNow wrote that day. It has no header
 * line, and holds measured values too.
 */
final class AirNowForecastFiles {

    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("'reportingarea_'yyyyMMdd'.dat'");
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("MM/dd/uu").withResolverStyle(ResolverStyle.STRICT);
    /**
     * AirNow gives the date a forecast was issued, not the time. Its fact sheet says all forecasts are
     * complete by 22:00 UTC.
     */
    private static final LocalTime ISSUE_TIME = LocalTime.of(22, 0);
    private static final Duration FORECAST_DAY = Duration.ofDays(1);

    private static final int VALUES = 17;
    private static final int ISSUE_DATE = 0;
    private static final int VALID_DATE = 1;
    private static final int TIME_ZONE = 3;
    private static final int DATA_TYPE = 5;
    private static final int LATITUDE = 9;
    private static final int LONGITUDE = 10;
    private static final int AQI = 12;
    private static final int CATEGORY = 13;

    /** What the pollutants of one forecast share. */
    private record ForecastKey(Instant issued, GeoPoint place, Instant dayStart) {}

    private AirNowForecastFiles() {}

    /**
     * One forecast per forecast area, day and issue date, the highest AQI across its pollutants, for the
     * areas inside {@code area}, in order of issue. Forecasts that no time in the span could use are left
     * out: those issued after it, and those for days that ended before it. Every UTC day of the span must
     * have its file.
     */
    static List<IssuedForecast> read(Path folder, BoundingBox area, Instant from, Instant to, List<String> problems) {
        Map<ForecastKey, Integer> highest = new LinkedHashMap<>();
        LocalDate last = to.atZone(ZoneOffset.UTC).toLocalDate();
        for (LocalDate day = from.atZone(ZoneOffset.UTC).toLocalDate(); !day.isAfter(last); day = day.plusDays(1)) {
            // A forecast stays in the files of later days. If it was changed there without a new issue
            // date, the change was made after its own day, so the first version is the one to keep.
            readDay(folder.resolve(FILE_NAME.format(day)), day, area, problems).forEach(highest::putIfAbsent);
        }
        List<IssuedForecast> forecasts = new ArrayList<>();
        highest.forEach((key, aqi) -> {
            if (!key.issued.isAfter(to) && key.dayStart.plus(FORECAST_DAY).isAfter(from)) {
                forecasts.add(new IssuedForecast(
                        key.issued, new AirQualityReading(key.place, key.dayStart, aqi, Kind.FORECAST)));
            }
        });
        forecasts.sort(Comparator.comparing(IssuedForecast::issued).thenComparing(issued -> issued.forecast().time()));
        return forecasts;
    }

    private static Map<ForecastKey, Integer> readDay(
            Path file, LocalDate day, BoundingBox area, List<String> problems) {
        if (!Files.isRegularFile(file)) {
            problems.add(file + ": no such file");
            return Map.of();
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (IOException e) {
            throw new UncheckedIOException(file + ": " + e, e);
        }
        Map<ForecastKey, Integer> highest = new LinkedHashMap<>();
        LocalDate latest = null;
        int problemsBefore = problems.size();
        for (int index = 0; index < lines.size(); index++) {
            // -1 keeps trailing empty values.
            String[] values = lines.get(index).split("\\|", -1);
            try {
                if (values.length != VALUES) {
                    throw new IllegalArgumentException(
                            "expected " + VALUES + " values separated by |, but found " + values.length);
                }
                if (!values[DATA_TYPE].equals("F")) {
                    continue;
                }
                LocalDate issued = date("issue", values[ISSUE_DATE]);
                if (latest == null || issued.isAfter(latest)) {
                    latest = issued;
                }
                GeoPoint place = new GeoPoint(number("latitude", values[LATITUDE]), number("longitude", values[LONGITUDE]));
                if (area.contains(place)) {
                    Instant dayStart = date("valid", values[VALID_DATE]).atStartOfDay().toInstant(offset(values[TIME_ZONE]));
                    highest.merge(
                            new ForecastKey(issued.atTime(ISSUE_TIME).toInstant(ZoneOffset.UTC), place, dayStart),
                            aqi(values),
                            Math::max);
                }
            } catch (IllegalArgumentException bad) {
                problems.add(file + " line " + (index + 1) + ": " + bad.getMessage());
            }
        }
        if (problems.size() == problemsBefore) {
            if (latest == null) {
                problems.add(file + ": has no forecasts");
            } else if (!latest.equals(day)) {
                problems.add(file + ": its latest forecast was issued on " + latest + ", not on the day in the file's name");
            }
        }
        return highest;
    }

    private static LocalDate date(String which, String value) {
        try {
            return LocalDate.parse(value, DATE);
        } catch (DateTimeException notADate) {
            throw new IllegalArgumentException(
                    "the " + which + " date must be a date such as 07/25/24, but was \"" + value + "\"");
        }
    }

    private static double number(String name, String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException notANumber) {
            throw new IllegalArgumentException("the " + name + " must be a number, but was \"" + value + "\"");
        }
    }

    private static ZoneOffset offset(String timeZone) {
        return ZoneOffset.ofHours(switch (timeZone) {
            case "EDT" -> -4;
            case "EST", "CDT" -> -5;
            case "CST", "MDT" -> -6;
            case "MST", "PDT" -> -7;
            case "PST", "AKDT" -> -8;
            case "AKST" -> -9;
            case "HST" -> -10;
            default -> throw new IllegalArgumentException(
                    "the time zone must be one AirNow uses in the United States, such as PDT, but was \"" + timeZone + "\"");
        });
    }

    /** The AQI, or the lowest of its category when the agency forecast only a category. */
    private static int aqi(String[] values) {
        if (!values[AQI].isEmpty()) {
            int aqi;
            try {
                aqi = Integer.parseInt(values[AQI]);
            } catch (NumberFormatException notAWholeNumber) {
                throw new IllegalArgumentException("the AQI must be a whole number, but was \"" + values[AQI] + "\"");
            }
            if (aqi < 0) {
                throw new IllegalArgumentException("an AQI cannot be negative, but was " + aqi);
            }
            return aqi;
        }
        return switch (values[CATEGORY]) {
            case "Good" -> 0;
            case "Moderate" -> 51;
            case "Unhealthy for Sensitive Groups" -> 101;
            case "Unhealthy" -> 151;
            case "Very Unhealthy" -> 201;
            case "Hazardous" -> 301;
            default -> throw new IllegalArgumentException(
                    "the AQI category must be one of EPA's six, such as Moderate, but was \"" + values[CATEGORY] + "\"");
        };
    }
}
