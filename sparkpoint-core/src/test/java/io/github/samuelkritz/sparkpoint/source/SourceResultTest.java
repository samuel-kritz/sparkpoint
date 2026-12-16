package io.github.samuelkritz.sparkpoint.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.FireDetection;
import io.github.samuelkritz.sparkpoint.observation.FireDetection.Confidence;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Fetched;
import io.github.samuelkritz.sparkpoint.source.SourceResult.Unavailable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceResultTest {

    private static final FireDetection FIRE =
            new FireDetection(new GeoPoint(39.8, -121.6), Instant.parse("2024-07-25T09:42:00Z"), Confidence.HIGH);

    @Test
    void fetchedHoldsTheObservations() {
        assertThat(new Fetched<>(List.of(FIRE)).observations()).containsExactly(FIRE);
    }

    @Test
    void fetchedMayHoldNoneBecauseNothingWasSeen() {
        assertThat(new Fetched<FireDetection>(List.of()).observations()).isEmpty();
    }

    @Test
    void fetchedIsNotChangedByLaterChangesToItsList() {
        List<FireDetection> fires = new ArrayList<>();
        Fetched<FireDetection> fetched = new Fetched<>(fires);

        fires.add(FIRE);

        assertThat(fetched.observations()).isEmpty();
    }

    @Test
    void unavailableSaysWhy() {
        assertThat(new Unavailable<FireDetection>("FIRMS did not answer").reason()).isEqualTo("FIRMS did not answer");
    }

    @Test
    void unavailableNeedsAReason() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Unavailable<FireDetection>(" "))
                .withMessage("an unavailable result must say why");
        assertThatNullPointerException().isThrownBy(() -> new Unavailable<FireDetection>(null));
        assertThatNullPointerException().isThrownBy(() -> new Fetched<FireDetection>(null));
    }
}
