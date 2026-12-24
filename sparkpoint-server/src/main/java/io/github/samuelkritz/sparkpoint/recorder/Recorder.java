package io.github.samuelkritz.sparkpoint.recorder;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.replay.IssuedForecast;
import io.github.samuelkritz.sparkpoint.replay.Recording;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Makes a recording for one area and time span from bulk files that are already on disk. */
public final class Recorder {

    private Recorder() {}

    /**
     * Without a forecast folder, the recording says no forecasts were recorded.
     *
     * @param firmsFiles     FIRMS yearly VIIRS files, one per satellite. A fire seen by two satellites is
     *                       recorded twice
     * @param airNowFolder   a folder with an AirNow {@code HourlyAQObs} file for every hour of the span
     * @param forecastFolder a folder with an AirNow daily file, {@code reportingarea_YYYYMMDD.dat}, for every
     *                       UTC day of the span
     * @throws InvalidBulkFilesException if a file is missing or not in the format, or does not cover the span
     * @throws UncheckedIOException if a file cannot be read
     */
    public static Recording record(
            List<Path> firmsFiles, Path airNowFolder, Optional<Path> forecastFolder, BoundingBox area, Instant from,
            Instant to) {
        List<String> problems = new ArrayList<>();
        List<FireDetection> fires = new ArrayList<>();
        Set<LocalDate> daysSeen = new HashSet<>();
        for (Path file : firmsFiles) {
            fires.addAll(FirmsFile.read(file, area, from, to, daysSeen, problems));
        }
        if (problems.isEmpty()) {
            requireEveryDay(from, to, daysSeen, problems);
        }
        // Stable, so detections at the same time stay in the order the files give them.
        fires.sort(Comparator.comparing(FireDetection::time));
        List<AirQualityReading> readings = AirNowHourlyFiles.read(airNowFolder, area, from, to, problems);
        List<IssuedForecast> forecasts = forecastFolder
                .map(folder -> AirNowForecastFiles.read(folder, area, from, to, problems))
                .orElse(List.of());
        if (!problems.isEmpty()) {
            throw new InvalidBulkFilesException(problems);
        }
        return new Recording(area, from, to, forecastFolder.isPresent(), fires, readings, forecasts);
    }

    /**
     * The files cover the whole United States, where some satellite sees something hot every day. A day
     * with nothing at all is an outage, and must not look free of fire.
     */
    private static void requireEveryDay(Instant from, Instant to, Set<LocalDate> daysSeen, List<String> problems) {
        LocalDate last = to.atZone(ZoneOffset.UTC).toLocalDate();
        for (LocalDate day = from.atZone(ZoneOffset.UTC).toLocalDate(); !day.isAfter(last); day = day.plusDays(1)) {
            if (!daysSeen.contains(day)) {
                problems.add(day + ": no FIRMS file has any detections on this day, so the satellites may have been out");
            }
        }
    }
}
