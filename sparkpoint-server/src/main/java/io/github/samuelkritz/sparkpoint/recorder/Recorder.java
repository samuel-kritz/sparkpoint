package io.github.samuelkritz.sparkpoint.recorder;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.replay.Recording;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Makes a recording for one area and time span from bulk files that are already on disk. */
public final class Recorder {

    private Recorder() {}

    /**
     * The recording says no forecasts were recorded: the hourly files hold only measured readings.
     *
     * @param firmsFiles   FIRMS yearly VIIRS files, one per satellite. A fire seen by two satellites is
     *                     recorded twice
     * @param airNowFolder a folder with an AirNow {@code HourlyAQObs} file for every hour of the span
     * @throws InvalidBulkFilesException if a file is missing or not in the format, or does not cover the span
     * @throws UncheckedIOException if a file cannot be read
     */
    public static Recording record(
            List<Path> firmsFiles, Path airNowFolder, BoundingBox area, Instant from, Instant to) {
        List<String> problems = new ArrayList<>();
        List<FireDetection> fires = new ArrayList<>();
        for (Path file : firmsFiles) {
            fires.addAll(FirmsFile.read(file, area, from, to, problems));
        }
        // Stable, so detections at the same time stay in the order the files give them.
        fires.sort(Comparator.comparing(FireDetection::time));
        List<AirQualityReading> readings = AirNowHourlyFiles.read(airNowFolder, area, from, to, problems);
        if (!problems.isEmpty()) {
            throw new InvalidBulkFilesException(problems);
        }
        return new Recording(area, from, to, false, fires, readings);
    }
}
