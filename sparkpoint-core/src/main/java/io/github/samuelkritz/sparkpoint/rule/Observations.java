package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import java.util.List;
import java.util.Objects;

/**
 * Everything the rules may look at in one evaluation. The rules judge only what they are given:
 * leaving out observations that are too old is done before them, by {@link ObservationAgeLimits}.
 *
 * @param fireDetections     satellite fire detections, in any order
 * @param airQualityReadings measured and forecast AQI readings, in any order
 */
public record Observations(List<FireDetection> fireDetections, List<AirQualityReading> airQualityReadings) {

    public Observations {
        fireDetections = List.copyOf(Objects.requireNonNull(fireDetections, "fireDetections"));
        airQualityReadings = List.copyOf(Objects.requireNonNull(airQualityReadings, "airQualityReadings"));
    }
}
