package io.github.samuelkritz.sparkpoint.replay;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.source.FireDataSource;
import io.github.samuelkritz.sparkpoint.source.SourceResult;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Instant;
import java.util.Objects;

/**
 * Answers fire detections from a recording. A request that reaches outside the recording's area or
 * span, even partly, is answered unavailable: the recording cannot say what was there.
 */
public final class ReplayFireSource implements FireDataSource {

    private final Recording recording;

    public ReplayFireSource(Recording recording) {
        this.recording = Objects.requireNonNull(recording, "recording");
    }

    @Override
    public SourceResult<FireDetection> fireDetections(BoundingBox area, Instant from, Instant to) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return recording.whyNotCovering(area, from, to)
                .<SourceResult<FireDetection>>map(Unavailable::new)
                .orElseGet(() -> new Fetched<>(recording.fireDetections().stream()
                        .filter(fire -> area.contains(fire.location()))
                        .filter(fire -> !fire.time().isBefore(from) && !fire.time().isAfter(to))
                        .toList()));
    }
}
