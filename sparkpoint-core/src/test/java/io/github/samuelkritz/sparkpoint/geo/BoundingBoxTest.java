package io.github.samuelkritz.sparkpoint.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.within;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Expected padding values were computed separately with spherical trigonometry, not with this
 * code: a distance {@code d} on a sphere of radius {@code R} spans {@code d / R} radians of
 * latitude, and the widest longitude a circle of that radius around latitude {@code φ} reaches is
 * {@code asin(sin(d / R) / cos(φ))}. The tangent-point tests check the same thing a second way,
 * through {@link GreatCircle#distanceKm}.
 */
class BoundingBoxTest {

    /** About a millimetre in degrees: far tighter than any distance the rules use. */
    private static final Offset<Double> TINY = within(1e-8);

    private static final double EARTH_RADIUS_KM = 6371.0088;

    @Nested
    class Construction {

        @Test
        void keepsItsEdges() {
            BoundingBox box = new BoundingBox(38.5, -122.5, 40.0, -121.0);

            assertThat(box.south()).isEqualTo(38.5);
            assertThat(box.west()).isEqualTo(-122.5);
            assertThat(box.north()).isEqualTo(40.0);
            assertThat(box.east()).isEqualTo(-121.0);
        }

        @Test
        void mayBeASinglePoint() {
            BoundingBox box = BoundingBox.around(new GeoPoint(39.0, -122.0));

            assertThat(box).isEqualTo(new BoundingBox(39.0, -122.0, 39.0, -122.0));
        }

        @Test
        void rejectsSouthAboveNorth() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new BoundingBox(40.0, -122.0, 39.0, -121.0))
                    .withMessageContaining("south edge (40.0)")
                    .withMessageContaining("north edge (39.0)");
        }

        @Test
        void rejectsWestBeyondEastBecauseCrossingTheAntimeridianIsNotSupported() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new BoundingBox(39.0, 179.0, 40.0, -179.0))
                    .withMessageContaining("antimeridian");
        }

        @Test
        void rejectsEdgesOutOfRange() {
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(-90.1, 0, 0, 0));
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(0, 0, 90.1, 0));
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(0, -180.1, 0, 0));
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(0, 0, 0, 180.1));
        }

        @Test
        void rejectsNotANumber() {
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(Double.NaN, 0, 0, 0));
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(0, Double.NaN, 0, 0));
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(0, 0, Double.NaN, 0));
            assertThatIllegalArgumentException().isThrownBy(() -> new BoundingBox(0, 0, 0, Double.NaN));
        }

        @Test
        void acceptsTheWholeWorld() {
            BoundingBox world = new BoundingBox(-90, -180, 90, 180);

            assertThat(world.contains(new GeoPoint(-90, -180))).isTrue();
            assertThat(world.contains(new GeoPoint(90, 180))).isTrue();
        }
    }

    @Nested
    class Contains {

        private final BoundingBox box = new BoundingBox(38.0, -123.0, 40.0, -121.0);

        @Test
        void includesPointsInsideAndOnTheEdges() {
            assertThat(box.contains(new GeoPoint(39.0, -122.0))).isTrue();
            assertThat(box.contains(new GeoPoint(38.0, -123.0))).isTrue();
            assertThat(box.contains(new GeoPoint(40.0, -121.0))).isTrue();
        }

        @Test
        void excludesPointsJustOutsideEachEdge() {
            assertThat(box.contains(new GeoPoint(37.999, -122.0))).isFalse();
            assertThat(box.contains(new GeoPoint(40.001, -122.0))).isFalse();
            assertThat(box.contains(new GeoPoint(39.0, -123.001))).isFalse();
            assertThat(box.contains(new GeoPoint(39.0, -120.999))).isFalse();
        }

        @Test
        void rejectsNull() {
            assertThatNullPointerException().isThrownBy(() -> box.contains(null));
        }
    }

    @Nested
    class Including {

        @Test
        void growsToTakeInAPoint() {
            BoundingBox box = BoundingBox.around(new GeoPoint(39.0, -122.0))
                    .including(new GeoPoint(40.0, -123.0))
                    .including(new GeoPoint(38.5, -121.5));

            assertThat(box).isEqualTo(new BoundingBox(38.5, -123.0, 40.0, -121.5));
        }

        @Test
        void isUnchangedByAPointAlreadyInside() {
            BoundingBox box = new BoundingBox(38.0, -123.0, 40.0, -121.0);

            assertThat(box.including(new GeoPoint(39.0, -122.0))).isEqualTo(box);
        }

        @Test
        void growsToTakeInAnotherBox() {
            BoundingBox box = new BoundingBox(38.0, -123.0, 39.0, -122.0)
                    .including(new BoundingBox(38.5, -122.5, 40.0, -121.0));

            assertThat(box).isEqualTo(new BoundingBox(38.0, -123.0, 40.0, -121.0));
        }

        @Test
        void rejectsNull() {
            BoundingBox box = new BoundingBox(38.0, -123.0, 40.0, -121.0);

            assertThatNullPointerException().isThrownBy(() -> box.including((GeoPoint) null));
            assertThatNullPointerException().isThrownBy(() -> box.including((BoundingBox) null));
        }
    }

    @Nested
    class PaddedBy {

        @Test
        void zeroLeavesTheBoxAlone() {
            BoundingBox box = new BoundingBox(38.0, -123.0, 40.0, -121.0);

            assertThat(box.paddedBy(0.0)).isEqualTo(box);
        }

        @Test
        void atTheEquatorPadsLatitudeAndLongitudeEqually() {
            // 25 km is 25 / 6371.0088 radians = 0.2248300909 degrees, along a meridian or the equator.
            BoundingBox padded = BoundingBox.around(new GeoPoint(0, 0)).paddedBy(25.0);

            assertThat(padded.south()).isCloseTo(-0.2248300909311345, TINY);
            assertThat(padded.north()).isCloseTo(0.2248300909311345, TINY);
            assertThat(padded.west()).isCloseTo(-0.2248300909311345, TINY);
            assertThat(padded.east()).isCloseTo(0.2248300909311345, TINY);
        }

        @Test
        void at60NorthPadsLongitudeAboutTwiceAsMuch() {
            // cos(60 degrees) is 0.5, so a degree of longitude is about half as long.
            BoundingBox padded = BoundingBox.around(new GeoPoint(60, 10)).paddedBy(25.0);

            assertThat(padded.north() - 60).isCloseTo(0.2248300909311345, TINY);
            assertThat(60 - padded.south()).isCloseTo(0.2248300909311345, TINY);
            assertThat(padded.east() - 10).isCloseTo(0.4496636438836563, TINY);
            assertThat(10 - padded.west()).isCloseTo(0.4496636438836563, TINY);
        }

        @Test
        void usesTheEdgeNearestAPoleForLongitude() {
            // A box from 30 to 60 north: the 60 degree edge needs the most longitude.
            BoundingBox padded = new BoundingBox(30, 10, 60, 20).paddedBy(25.0);

            assertThat(padded.east() - 20).isCloseTo(0.4496636438836563, TINY);
        }

        @Test
        void usesTheEdgeNearestAPoleInTheSouthToo() {
            BoundingBox padded = new BoundingBox(-60, 10, -30, 20).paddedBy(25.0);

            assertThat(10 - padded.west()).isCloseTo(0.4496636438836563, TINY);
            assertThat(padded.south()).isCloseTo(-60.2248300909311345, TINY);
        }

        @Test
        void theWidestPointOfTheCircleLandsExactlyOnTheNewEdge() {
            // Checked a second way: the westernmost point within 25 km of (60, 10) lies at latitude
            // asin(sin 60 / cos(25 / R)) = 60.000764 and on the padded west edge, and is 25 km away.
            GeoPoint corner = new GeoPoint(60, 10);
            BoundingBox padded = BoundingBox.around(corner).paddedBy(25.0);

            GeoPoint widest = new GeoPoint(60.00076405509038, padded.west());

            assertThat(GreatCircle.distanceKm(corner, widest)).isCloseTo(25.0, within(1e-6));
        }

        @Test
        void rejectsAPaddingThatWouldReachAPole() {
            double justOver = (90 - 89.9) * Math.PI / 180 * EARTH_RADIUS_KM + 0.1;

            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new BoundingBox(89.0, 0, 89.9, 10).paddedBy(justOver))
                    .withMessageContaining("North Pole");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new BoundingBox(-89.9, 0, -89.0, 10).paddedBy(justOver))
                    .withMessageContaining("South Pole");
        }

        @Test
        void rejectsAPaddingThatWouldCrossTheAntimeridian() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new BoundingBox(0, 179.9, 1, 179.95).paddedBy(25.0))
                    .withMessageContaining("antimeridian");
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new BoundingBox(0, -179.95, 1, -179.9).paddedBy(25.0))
                    .withMessageContaining("antimeridian");
        }

        @Test
        void rejectsANegativeOrNonNumericPadding() {
            BoundingBox box = new BoundingBox(38.0, -123.0, 40.0, -121.0);

            assertThatIllegalArgumentException().isThrownBy(() -> box.paddedBy(-1.0));
            assertThatIllegalArgumentException().isThrownBy(() -> box.paddedBy(Double.NaN));
            assertThatIllegalArgumentException().isThrownBy(() -> box.paddedBy(Double.POSITIVE_INFINITY));
        }
    }
}
