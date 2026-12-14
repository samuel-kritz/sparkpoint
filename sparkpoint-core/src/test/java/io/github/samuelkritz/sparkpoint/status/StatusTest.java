package io.github.samuelkritz.sparkpoint.status;

import static io.github.samuelkritz.sparkpoint.status.Status.CLEAR;
import static io.github.samuelkritz.sparkpoint.status.Status.DELAYED;
import static io.github.samuelkritz.sparkpoint.status.Status.DISRUPTED;
import static io.github.samuelkritz.sparkpoint.status.Status.WATCH;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

// The severity order CLEAR < WATCH < DELAYED < DISRUPTED is the one approved in docs/PLAN.md section 3.
class StatusTest {

    @ParameterizedTest
    @CsvSource({
        "WATCH, CLEAR",
        "DELAYED, CLEAR",
        "DELAYED, WATCH",
        "DISRUPTED, CLEAR",
        "DISRUPTED, WATCH",
        "DISRUPTED, DELAYED",
    })
    void oneStatusIsMoreSevereThanAnother(Status worse, Status better) {
        assertThat(worse.isMoreSevereThan(better)).isTrue();
        assertThat(better.isMoreSevereThan(worse)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(Status.class)
    void noStatusIsMoreSevereThanItself(Status status) {
        assertThat(status.isMoreSevereThan(status)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "CLEAR, CLEAR, CLEAR",
        "CLEAR, WATCH, WATCH",
        "WATCH, CLEAR, WATCH",
        "WATCH, DELAYED, DELAYED",
        "DISRUPTED, DELAYED, DISRUPTED",
        "DELAYED, DISRUPTED, DISRUPTED",
    })
    void theMostSevereOfTwoIsTheWorseOne(Status first, Status second, Status expected) {
        assertThat(Status.mostSevere(first, second)).isEqualTo(expected);
    }

    @Test
    void thereAreExactlyFourStatuses() {
        assertThat(Status.values()).containsExactlyInAnyOrder(CLEAR, WATCH, DELAYED, DISRUPTED);
    }
}
