package io.github.samuelkritz.sparkpoint.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.chain.NodeId;
import io.github.samuelkritz.sparkpoint.chain.Route;
import io.github.samuelkritz.sparkpoint.status.UpstreamDelayed.Cause;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class UpstreamDelayedTest {

    private static final Route ORCHARD_TO_HULLER = new Route(new NodeId("orchard"), new NodeId("huller"), 2.0);

    @ParameterizedTest
    @EnumSource(Cause.class)
    void alwaysMeansDelayed(Cause cause) {
        assertThat(new UpstreamDelayed(ORCHARD_TO_HULLER, cause, 2.0).status()).isEqualTo(Status.DELAYED);
    }

    @Test
    void keepsWhatItWasGiven() {
        UpstreamDelayed reason = new UpstreamDelayed(ORCHARD_TO_HULLER, Cause.UPSTREAM_DISRUPTED, 2.0);

        assertThat(reason.route()).isEqualTo(ORCHARD_TO_HULLER);
        assertThat(reason.cause()).isEqualTo(Cause.UPSTREAM_DISRUPTED);
        assertThat(reason.delayHours()).isEqualTo(2.0);
    }

    @Test
    void needsARouteAndACause() {
        assertThatNullPointerException().isThrownBy(() -> new UpstreamDelayed(null, Cause.ROUTE_DISRUPTED, 2.0));
        assertThatNullPointerException().isThrownBy(() -> new UpstreamDelayed(ORCHARD_TO_HULLER, null, 2.0));
    }

    @ParameterizedTest
    @ValueSource(doubles = {-0.5, Double.NaN, Double.POSITIVE_INFINITY})
    void needsADelayOfZeroOrMoreHours(double hours) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new UpstreamDelayed(ORCHARD_TO_HULLER, Cause.UPSTREAM_DELAYED, hours));
    }

    @Test
    void mayHaveNoDelayAtAll() {
        // A route the user says takes no time still carries the problem downstream.
        Route sameSite = new Route(new NodeId("huller"), new NodeId("sheller"), 0.0);

        assertThat(new UpstreamDelayed(sameSite, Cause.UPSTREAM_DISRUPTED, 0.0).status()).isEqualTo(Status.DELAYED);
    }
}
