package io.github.samuelkritz.sparkpoint.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MissingDataTest {

    @Test
    void keepsWhichRuleCouldNotRunAndWhy() {
        MissingData gap = new MissingData("air quality", "no air monitor within 50 km");

        assertThat(gap.rule()).isEqualTo("air quality");
        assertThat(gap.what()).isEqualTo("no air monitor within 50 km");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void needsTheRuleToBeNamed(String rule) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new MissingData(rule, "no air monitor within 50 km"))
                .withMessage("missing data must name the rule that needed it");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void needsToSayWhatIsMissing(String what) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new MissingData("air quality", what))
                .withMessage("missing data must say what is missing");
    }

    @Test
    void needsEveryField() {
        assertThatNullPointerException().isThrownBy(() -> new MissingData(null, "x")).withMessage("rule");
        assertThatNullPointerException().isThrownBy(() -> new MissingData("x", null)).withMessage("what");
    }
}
