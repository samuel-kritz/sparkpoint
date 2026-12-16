package io.github.samuelkritz.sparkpoint.source;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import java.time.Instant;

/**
 * Where fire detections come from: a live service such as NASA FIRMS, or a recording.
 *
 * <p>Implementations do the I/O; core only defines what they answer. A source never throws for a
 * failure it can describe: it answers {@link SourceResult.Unavailable} with the reason instead.
 */
public interface FireDataSource {

    /**
     * The fire detections inside {@code area} whose observation time is from {@code from} to
     * {@code to}, both included.
     */
    SourceResult<FireDetection> fireDetections(BoundingBox area, Instant from, Instant to);
}
