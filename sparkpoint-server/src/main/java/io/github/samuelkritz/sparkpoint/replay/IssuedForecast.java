package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import java.time.Instant;
import java.util.Objects;

/**
 * A recorded forecast and when it was issued, so that a replay does not show it any earlier.
 *
 * @param issued   the issue time
 * @param forecast the forecast itself; its time is the start of the day it forecasts
 */
public record IssuedForecast(Instant issued, AirQualityReading forecast) {

    public IssuedForecast {
        Objects.requireNonNull(issued, "issued");
        Objects.requireNonNull(forecast, "forecast");
        if (forecast.kind() != Kind.FORECAST) {
            throw new IllegalArgumentException("only a forecast has an issue time, but this is " + forecast);
        }
    }
}
