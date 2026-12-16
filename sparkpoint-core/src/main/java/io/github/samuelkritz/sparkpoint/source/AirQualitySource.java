package io.github.samuelkritz.sparkpoint.source;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import java.time.Instant;

/**
 * Where air-quality readings come from: a live service such as EPA AirNow, or a recording.
 *
 * <p>Measured readings and forecasts are asked for separately, because they come from different
 * places (AirNow serves them from different endpoints, and a recording may have no forecasts), so
 * one can be unavailable while the other is not. Implementations do the I/O; core only defines what
 * they answer. A source never throws for a failure it can describe: it answers
 * {@link SourceResult.Unavailable} with the reason instead.
 */
public interface AirQualitySource {

    /**
     * The measured readings ({@link AirQualityReading.Kind#OBSERVED}) inside {@code area} whose
     * observation time is from {@code from} to {@code to}, both included.
     */
    SourceResult<AirQualityReading> measured(BoundingBox area, Instant from, Instant to);

    /**
     * The forecasts ({@link AirQualityReading.Kind#FORECAST}) for areas inside {@code area} that are
     * current at {@code at}: the forecast for the day that includes {@code at}, and for days after
     * it, as far as the source has them.
     */
    SourceResult<AirQualityReading> forecasts(BoundingBox area, Instant at);
}
