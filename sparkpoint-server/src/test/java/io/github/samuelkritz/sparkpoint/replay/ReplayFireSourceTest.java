package io.github.samuelkritz.sparkpoint.replay;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.source.FireDataSource;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReplayFireSourceTest implements FireDataSourceContract {

    @Override
    public FireDataSource sourceHolding(List<FireDetection> detections) {
        return new ReplayFireSource(new Recording(COVERED_AREA, COVERED_FROM, COVERED_TO, true, detections, List.of(), List.of()));
    }

    @Override
    public FireDataSource sourceThatCannotAnswer() {
        // A recording of somewhere else entirely.
        BoundingBox elsewhere = new BoundingBox(34.0, -119.0, 35.0, -118.0);
        return new ReplayFireSource(new Recording(elsewhere, COVERED_FROM, COVERED_TO, true, List.of(), List.of(), List.of()));
    }

    private final FireDataSource source = sourceHolding(List.of());

    @Test
    void isUnavailableWhenTheAreaAskedReachesOutsideTheRecording() {
        BoundingBox overTheNorthEdge = new BoundingBox(40.0, -122.0, 41.0, -121.5);

        assertThat(source.fireDetections(overTheNorthEdge, ASKED_FROM, ASKED_TO)).isEqualTo(new Unavailable<>(
                "the recording covers latitude 39.0 to 40.5 and longitude -122.5 to -121.0, which is not all of"
                        + " the area asked for (latitude 40.0 to 41.0 and longitude -122.0 to -121.5)"));
    }

    @Test
    void isUnavailableWhenTheWindowStartsBeforeTheRecording() {
        Instant beforeTheRecording = Instant.parse("2024-07-24T12:00:00Z");

        assertThat(source.fireDetections(ASKED_AREA, beforeTheRecording, ASKED_TO)).isEqualTo(new Unavailable<>(
                "the recording covers 2024-07-25T00:00:00Z to 2024-07-28T00:00:00Z, which is not all of"
                        + " the time asked for (2024-07-24T12:00:00Z to 2024-07-27T00:00:00Z)"));
    }

    @Test
    void isUnavailableWhenTheWindowEndsAfterTheRecording() {
        Instant afterTheRecording = Instant.parse("2024-07-28T00:00:01Z");

        assertThat(source.fireDetections(ASKED_AREA, ASKED_FROM, afterTheRecording)).isInstanceOf(Unavailable.class);
    }

    @Test
    void answersForTheWholeRecordingExactly() {
        assertThat(source.fireDetections(COVERED_AREA, COVERED_FROM, COVERED_TO))
                .isNotInstanceOf(Unavailable.class);
    }
}
