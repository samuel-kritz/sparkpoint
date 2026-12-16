package io.github.samuelkritz.sparkpoint.source;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.Observation;
import io.github.samuelkritz.sparkpoint.observation.ObservationKind;
import io.github.samuelkritz.sparkpoint.rule.ObservationAgeLimits;
import io.github.samuelkritz.sparkpoint.rule.Observations;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The fire and air-quality data sources together, asked for everything the rules need at one time.
 *
 * <p>Each source is asked for no more than the rules can use:
 *
 * <ul>
 *   <li>fire detections as far back as their age limit;
 *   <li>measured readings as far back as their age limit or one day, whichever is longer. The extra
 *       readings are dropped by the age limit later, but they let the air-quality rule say that a
 *       monitor nearby has stopped reporting, rather than that there is no monitor;
 *   <li>forecasts current at the time.
 * </ul>
 *
 * <p>A source that answers {@link Unavailable} marks its kind unavailable in the result, with the
 * reason; the others are still used.
 *
 * @param fire       where fire detections come from
 * @param airQuality where measured and forecast air quality come from
 */
public record DataSources(FireDataSource fire, AirQualitySource airQuality) {

    /** How far back measured readings are asked for at least, so a quiet monitor is still seen. */
    static final Duration MEASURED_LOOKBACK = Duration.ofDays(1);

    public DataSources {
        Objects.requireNonNull(fire, "fire");
        Objects.requireNonNull(airQuality, "airQuality");
    }

    /**
     * Asks every source about {@code area} at observation time {@code at}. The result is not yet
     * filtered by age: the chain evaluator does that, so it holds for observations from anywhere.
     * Evaluate the result with a clock that reads {@code at} (in a replay, {@code Clock.fixed(at, ...)});
     * otherwise the evaluator's age limits measure from a different time and may drop what was fetched.
     *
     * @throws IllegalStateException if the air-quality source answers with the wrong kind of reading
     */
    public Observations fetch(BoundingBox area, Instant at, ObservationAgeLimits ageLimits) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(ageLimits, "ageLimits");

        Map<ObservationKind, String> unavailable = new EnumMap<>(ObservationKind.class);
        Duration fireAge = Duration.ofHours(ageLimits.fireDetectionMaxAgeHours());
        List<FireDetection> fires = observationsOrNone(
                fire.fireDetections(area, at.minus(fireAge), at), ObservationKind.FIRE_DETECTIONS, unavailable);

        Duration measuredAge = Duration.ofHours(ageLimits.airQualityMaxAgeHours());
        Duration lookback = measuredAge.compareTo(MEASURED_LOOKBACK) > 0 ? measuredAge : MEASURED_LOOKBACK;
        List<AirQualityReading> measured = observationsOrNone(
                airQuality.measured(area, at.minus(lookback), at), ObservationKind.MEASURED_AIR_QUALITY, unavailable);
        List<AirQualityReading> forecasts = observationsOrNone(
                airQuality.forecasts(area, at), ObservationKind.AIR_QUALITY_FORECASTS, unavailable);
        requireKind(measured, Kind.OBSERVED, "measured readings", "a forecast");
        requireKind(forecasts, Kind.FORECAST, "forecasts", "a measured reading");

        List<AirQualityReading> readings = new ArrayList<>(measured);
        readings.addAll(forecasts);
        return new Observations(fires, readings, List.of(), unavailable);
    }

    private static <T extends Observation> List<T> observationsOrNone(
            SourceResult<T> result, ObservationKind kind, Map<ObservationKind, String> unavailable) {
        return switch (result) {
            case Fetched<T> fetched -> fetched.observations();
            case Unavailable<T> notFetched -> {
                unavailable.put(kind, notFetched.reason());
                yield List.of();
            }
        };
    }

    private static void requireKind(List<AirQualityReading> readings, Kind kind, String asked, String wrong) {
        if (readings.stream().anyMatch(reading -> reading.kind() != kind)) {
            throw new IllegalStateException(
                    "the air-quality source answered a request for " + asked + " with " + wrong);
        }
    }
}
