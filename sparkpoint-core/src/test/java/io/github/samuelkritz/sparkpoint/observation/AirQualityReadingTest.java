package io.github.samuelkritz.sparkpoint.observation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.observation.AirQualityReading.Kind;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AirQualityReadingTest {

    private static final GeoPoint CHICO_MONITOR = new GeoPoint(39.7575, -121.8422);
    private static final Instant HOUR = Instant.parse("2024-07-26T20:00:00Z");

    @Test
    void keepsWhereWhenHowBadAndWhetherItIsAForecast() {
        AirQualityReading reading = new AirQualityReading(CHICO_MONITOR, HOUR, 187, Kind.FORECAST);

        assertThat(reading.location()).isEqualTo(CHICO_MONITOR);
        assertThat(reading.time()).isEqualTo(HOUR);
        assertThat(reading.aqi()).isEqualTo(187);
        assertThat(reading.kind()).isEqualTo(Kind.FORECAST);
    }

    @Test
    void isAnObservation() {
        Observation observation = new AirQualityReading(CHICO_MONITOR, HOUR, 42, Kind.OBSERVED);

        assertThat(observation.location()).isEqualTo(CHICO_MONITOR);
        assertThat(observation.time()).isEqualTo(HOUR);
    }

    // 0 is the cleanest air on the index. The published scale tops out at 500, but heavy smoke
    // has been reported above it, so there is no upper limit.
    @ParameterizedTest
    @ValueSource(ints = {0, 500, 640})
    void acceptsAnyAqiFromZeroUp(int aqi) {
        assertThat(new AirQualityReading(CHICO_MONITOR, HOUR, aqi, Kind.OBSERVED).aqi()).isEqualTo(aqi);
    }

    @Test
    void rejectsANegativeAqi() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new AirQualityReading(CHICO_MONITOR, HOUR, -1, Kind.OBSERVED))
                .withMessage("an AQI cannot be negative, but was -1");
    }

    @Test
    void needsEveryField() {
        assertThatNullPointerException()
                .isThrownBy(() -> new AirQualityReading(null, HOUR, 50, Kind.OBSERVED))
                .withMessage("location");
        assertThatNullPointerException()
                .isThrownBy(() -> new AirQualityReading(CHICO_MONITOR, null, 50, Kind.OBSERVED))
                .withMessage("time");
        assertThatNullPointerException()
                .isThrownBy(() -> new AirQualityReading(CHICO_MONITOR, HOUR, 50, null))
                .withMessage("kind");
    }
}
