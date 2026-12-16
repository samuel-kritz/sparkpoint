package io.github.samuelkritz.sparkpoint.replay;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samuelkritz.sparkpoint.geo.BoundingBox;
import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.source.FireDataSource;
import io.github.samuelkritz.sparkpoint.source.SourceResult;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What every {@link FireDataSource} must do, whatever it reads from. A test class for an adapter
 * implements this interface and says how to build a source holding given detections; the tests here
 * then run against it.
 *
 * <p>The source is asked about a smaller box and window inside {@link #COVERED_AREA} and
 * {@link #COVERED_FROM} to {@link #COVERED_TO}, so detections can be placed just outside what was
 * asked while still being ones the source holds.
 */
interface FireDataSourceContract {

    /** The area every source built for these tests can answer for. */
    BoundingBox COVERED_AREA = new BoundingBox(39.0, -122.5, 40.5, -121.0);
    Instant COVERED_FROM = Instant.parse("2024-07-25T00:00:00Z");
    Instant COVERED_TO = Instant.parse("2024-07-28T00:00:00Z");

    /** What the tests ask about, inside the covered area and time. */
    BoundingBox ASKED_AREA = new BoundingBox(39.5, -122.0, 40.0, -121.5);
    Instant ASKED_FROM = Instant.parse("2024-07-26T00:00:00Z");
    Instant ASKED_TO = Instant.parse("2024-07-27T00:00:00Z");

    GeoPoint INSIDE = new GeoPoint(39.75, -121.75);
    Instant DURING = Instant.parse("2024-07-26T09:42:00Z");

    /**
     * A source that can answer for the covered area and time, holding exactly these detections, all
     * of which are inside them.
     */
    FireDataSource sourceHolding(List<FireDetection> detections);

    /** A source that cannot answer about the asked area and window, for whatever reason it has. */
    FireDataSource sourceThatCannotAnswer();

    private SourceResult<FireDetection> ask(List<FireDetection> held) {
        return sourceHolding(held).fireDetections(ASKED_AREA, ASKED_FROM, ASKED_TO);
    }

    private static FireDetection at(GeoPoint place, Instant time) {
        return new FireDetection(place, time, Confidence.NOMINAL);
    }

    @Test
    default void answersTheDetectionsInsideTheAreaAsked() {
        FireDetection inside = at(INSIDE, DURING);
        FireDetection north = at(new GeoPoint(40.2, -121.75), DURING);
        FireDetection west = at(new GeoPoint(39.75, -122.3), DURING);

        assertThat(ask(List.of(north, inside, west))).isEqualTo(new Fetched<>(List.of(inside)));
    }

    @Test
    default void countsADetectionOnTheEdgeOfTheAreaAsInside() {
        FireDetection onSouthEdge = at(new GeoPoint(39.5, -121.75), DURING);
        FireDetection onEastCorner = at(new GeoPoint(40.0, -121.5), DURING);

        assertThat(ask(List.of(onSouthEdge, onEastCorner))).isEqualTo(new Fetched<>(List.of(onSouthEdge, onEastCorner)));
    }

    @Test
    default void answersTheDetectionsFromTheStartOfTheWindowToItsEndBothIncluded() {
        FireDetection justBefore = at(INSIDE, Instant.parse("2024-07-25T23:59:00Z"));
        FireDetection atStart = at(INSIDE, ASKED_FROM);
        FireDetection atEnd = at(INSIDE, ASKED_TO);
        FireDetection justAfter = at(INSIDE, Instant.parse("2024-07-27T00:01:00Z"));

        assertThat(ask(List.of(justBefore, atStart, atEnd, justAfter))).isEqualTo(new Fetched<>(List.of(atStart, atEnd)));
    }

    @Test
    default void answersThatItSawNothingWhenNoDetectionIsInTheAreaAndWindow() {
        FireDetection elsewhere = at(new GeoPoint(40.4, -121.1), DURING);

        assertThat(ask(List.of(elsewhere))).isEqualTo(new Fetched<FireDetection>(List.of()));
        assertThat(ask(List.of())).isEqualTo(new Fetched<FireDetection>(List.of()));
    }

    @Test
    default void answersUnavailableWhenItCannotAnswer() {
        assertThat(sourceThatCannotAnswer().fireDetections(ASKED_AREA, ASKED_FROM, ASKED_TO))
                .isInstanceOf(Unavailable.class);
    }
}
