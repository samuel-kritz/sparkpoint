package io.github.samuelkritz.sparkpoint.rule;

import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * How old an observation may be before the rules ignore it. A fire that a satellite saw two days ago,
 * or the air quality this morning, says little about now.
 *
 * <p>An observation exactly at its limit still counts, as a fire exactly on a radius does. A forecast
 * has no age limit: it counts until the end of the day it forecasts, which is the 24 hours from its
 * time, the start of that day.
 *
 * <p>Neither limit has a default; both come from the rules file.
 *
 * @param fireDetectionMaxAgeHours fire detections older than this many hours are ignored; at least 1
 * @param airQualityMaxAgeHours    measured air-quality readings older than this many hours are
 *                                 ignored; at least 1
 */
public record ObservationAgeLimits(int fireDetectionMaxAgeHours, int airQualityMaxAgeHours) {

    /** How long a forecast's day lasts, from the start time it carries. */
    private static final Duration FORECAST_DAY = Duration.ofDays(1);

    public ObservationAgeLimits {
        requireAtLeastOneHour("fire detection age limit", fireDetectionMaxAgeHours);
        requireAtLeastOneHour("air-quality age limit", airQualityMaxAgeHours);
    }

    /**
     * The observations that are still current at {@code now}, in their original order. Measured
     * readings left out for age are added to the outdated ones; which kinds were unavailable is kept.
     */
    public Observations currentAt(Instant now, Observations observations) {
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(observations, "observations");
        Instant oldestFire = now.minus(Duration.ofHours(fireDetectionMaxAgeHours));
        Instant oldestMeasurement = now.minus(Duration.ofHours(airQualityMaxAgeHours));
        List<FireDetection> fires = observations.fireDetections().stream()
                .filter(fire -> !fire.time().isBefore(oldestFire))
                .toList();
        List<AirQualityReading> readings = new ArrayList<>();
        List<AirQualityReading> outdated = new ArrayList<>(observations.outdatedAirQualityReadings());
        for (AirQualityReading reading : observations.airQualityReadings()) {
            switch (reading.kind()) {
                case OBSERVED -> (reading.time().isBefore(oldestMeasurement) ? outdated : readings).add(reading);
                case FORECAST -> {
                    if (now.isBefore(reading.time().plus(FORECAST_DAY))) {
                        readings.add(reading);
                    }
                }
            }
        }
        return new Observations(fires, readings, outdated, observations.unavailable());
    }

    private static void requireAtLeastOneHour(String name, int hours) {
        if (hours < 1) {
            throw new IllegalArgumentException("the " + name + " must be at least 1 hour, but was " + hours);
        }
    }
}
