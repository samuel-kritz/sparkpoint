package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading;
import io.github.samuelkritz.sparkpoint.source.AirQualitySource;
import io.github.samuelkritz.sparkpoint.source.SourceResult;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Answers measured and forecast air quality from a recording. A request that reaches outside the
 * recording's area or span, even partly, is answered unavailable, and so are forecasts from a recording
 * that has none. A forecast is answered only from its issue time on, and only until a newer one for the
 * same place and day is issued.
 */
public final class ReplayAirQualitySource implements AirQualitySource {

    /** How long a forecast lasts from its time, the start of the day it forecasts. */
    private static final Duration FORECAST_DAY = Duration.ofDays(1);

    private final Recording recording;

    public ReplayAirQualitySource(Recording recording) {
        this.recording = Objects.requireNonNull(recording, "recording");
    }

    @Override
    public SourceResult<AirQualityReading> measured(BoundingBox area, Instant from, Instant to) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return recording.whyNotCovering(area, from, to)
                .<SourceResult<AirQualityReading>>map(Unavailable::new)
                .orElseGet(() -> new Fetched<>(recording.airQualityReadings().stream()
                        .filter(reading -> area.contains(reading.location()))
                        .filter(reading -> Recording.within(from, to, reading.time()))
                        .toList()));
    }

    @Override
    public SourceResult<AirQualityReading> forecasts(BoundingBox area, Instant at) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(at, "at");
        if (!recording.forecastsRecorded()) {
            return new Unavailable<>("the recording has no air-quality forecasts");
        }
        return recording.whyNotCovering(area, at, at)
                .<SourceResult<AirQualityReading>>map(Unavailable::new)
                .orElseGet(() -> new Fetched<>(latestIssuedBy(at).stream()
                        .filter(forecast -> area.contains(forecast.location()))
                        .filter(forecast -> at.isBefore(forecast.time().plus(FORECAST_DAY)))
                        .toList()));
    }

    /** For each place and day, the latest forecast issued by {@code at}. Later ones were not known yet. */
    private List<AirQualityReading> latestIssuedBy(Instant at) {
        Map<PlaceAndDay, IssuedForecast> latest = new LinkedHashMap<>();
        for (IssuedForecast candidate : recording.forecasts()) {
            if (!candidate.issued().isAfter(at)) {
                AirQualityReading forecast = candidate.forecast();
                latest.merge(new PlaceAndDay(forecast.location(), forecast.time()), candidate,
                        (known, other) -> other.issued().isAfter(known.issued()) ? other : known);
            }
        }
        return latest.values().stream().map(IssuedForecast::forecast).toList();
    }

    private record PlaceAndDay(GeoPoint place, Instant dayStart) {}
}
