package io.github.samuelkritz.sparkpoint.propagation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class ChainImpactTest {

    @Test
    void countsDisruptedAndDelayedAsAffectedButNotWatch() {
        ChainImpact impact = new ChainImpact(10, 2, 3, 4, 1, 0, OptionalDouble.of(9.0));

        assertThat(impact.affected()).isEqualTo(5);
    }

    @Test
    void mustCountEveryNodeAtExactlyOneStatus() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ChainImpact(10, 2, 3, 4, 2, 0, OptionalDouble.empty()));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ChainImpact(10, 2, 3, 4, 0, 0, OptionalDouble.empty()));
    }

    @Test
    void needsALongestDelayEvenIfEmpty() {
        assertThatNullPointerException().isThrownBy(() -> new ChainImpact(1, 0, 0, 0, 1, 0, null));
    }
}
