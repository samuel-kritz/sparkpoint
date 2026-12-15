package io.github.samuelkritz.sparkpoint.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.within;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Expected values come from two sources that do not share code with the implementation: exact arc
 * lengths on the sphere (one degree of a great circle is R * pi / 180), and reference distances
 * computed separately with 3-D vector geometry.
 */
class GreatCircleTest {

    /** One metre. Far tighter than satellite fire detections, which are accurate to hundreds of metres. */
    private static final Offset<Double> ONE_METRE = within(0.001);

    private static final double ONE_DEGREE_KM = 111.19508;

    private static final GeoPoint ORIGIN = new GeoPoint(0, 0);
    private static final GeoPoint SEATTLE = new GeoPoint(47.6062, -122.3321);
    private static final GeoPoint CHICO = new GeoPoint(39.7285, -121.8375);
    private static final GeoPoint SACRAMENTO = new GeoPoint(38.5816, -121.4944);

    @Nested
    class DistanceBetweenTwoPoints {

        @Test
        void isZeroForTheSamePoint() {
            assertThat(GreatCircle.distanceKm(CHICO, CHICO)).isZero();
        }

        @Test
        void oneDegreeOfLatitudeIsAbout111Km() {
            assertThat(GreatCircle.distanceKm(ORIGIN, new GeoPoint(1, 0))).isCloseTo(ONE_DEGREE_KM, ONE_METRE);
        }

        @Test
        void oneDegreeOfLongitudeAtTheEquatorIsAbout111Km() {
            assertThat(GreatCircle.distanceKm(ORIGIN, new GeoPoint(0, 1))).isCloseTo(ONE_DEGREE_KM, ONE_METRE);
        }

        @Test
        void oneDegreeOfLongitudeShrinksAwayFromTheEquator() {
            double at60North = GreatCircle.distanceKm(new GeoPoint(60, 0), new GeoPoint(60, 1));

            // cos(60 degrees) is 0.5, so a degree of longitude is roughly half as long.
            assertThat(at60North).isCloseTo(ONE_DEGREE_KM / 2, within(0.01));
        }

        @Test
        void aQuarterOfTheWayAroundTheEquator() {
            assertThat(GreatCircle.distanceKm(ORIGIN, new GeoPoint(0, 90))).isCloseTo(10007.55722, ONE_METRE);
        }

        @Test
        void oppositeSidesOfTheEarth() {
            assertThat(GreatCircle.distanceKm(ORIGIN, new GeoPoint(0, 180))).isCloseTo(20015.11444, ONE_METRE);
        }

        @Test
        void takesTheShortWayAcrossTheAntimeridian() {
            GeoPoint justWestOfTheLine = new GeoPoint(0, 179.5);
            GeoPoint justEastOfTheLine = new GeoPoint(0, -179.5);

            assertThat(GreatCircle.distanceKm(justWestOfTheLine, justEastOfTheLine))
                    .isCloseTo(ONE_DEGREE_KM, ONE_METRE);
        }

        @Test
        void matchesReferenceDistancesBetweenRealPlaces() {
            assertThat(GreatCircle.distanceKm(SEATTLE, CHICO)).isCloseTo(876.85909, ONE_METRE);
            assertThat(GreatCircle.distanceKm(CHICO, SACRAMENTO)).isCloseTo(130.91571, ONE_METRE);
        }

        @Test
        void isTheSameInBothDirections() {
            assertThat(GreatCircle.distanceKm(SEATTLE, CHICO))
                    .isCloseTo(GreatCircle.distanceKm(CHICO, SEATTLE), within(1e-9));
        }

        @Test
        void rejectsNullPoints() {
            assertThatNullPointerException().isThrownBy(() -> GreatCircle.distanceKm(null, CHICO));
            assertThatNullPointerException().isThrownBy(() -> GreatCircle.distanceKm(CHICO, null));
        }
    }

    @Nested
    class DistanceFromAPointToARoute {

        private static final GeoPoint ROUTE_START = new GeoPoint(0, 0);
        private static final GeoPoint ROUTE_END = new GeoPoint(0, 10);

        @Test
        void besideTheMiddleOfTheRouteIsThePerpendicularDistance() {
            GeoPoint oneDegreeNorthOfMidRoute = new GeoPoint(1, 5);

            assertThat(GreatCircle.distanceToSegmentKm(oneDegreeNorthOfMidRoute, ROUTE_START, ROUTE_END))
                    .isCloseTo(ONE_DEGREE_KM, ONE_METRE);
        }

        @Test
        void isTheSameOnEitherSideOfTheRoute() {
            double north = GreatCircle.distanceToSegmentKm(new GeoPoint(1, 5), ROUTE_START, ROUTE_END);
            double south = GreatCircle.distanceToSegmentKm(new GeoPoint(-1, 5), ROUTE_START, ROUTE_END);

            assertThat(south).isCloseTo(north, within(1e-9));
        }

        @Test
        void onTheRouteIsZero() {
            assertThat(GreatCircle.distanceToSegmentKm(new GeoPoint(0, 4), ROUTE_START, ROUTE_END))
                    .isCloseTo(0.0, ONE_METRE);
        }

        @Test
        void atEitherEndOfTheRouteIsZero() {
            assertThat(GreatCircle.distanceToSegmentKm(ROUTE_START, ROUTE_START, ROUTE_END))
                    .isCloseTo(0.0, ONE_METRE);
            assertThat(GreatCircle.distanceToSegmentKm(ROUTE_END, ROUTE_START, ROUTE_END))
                    .isCloseTo(0.0, ONE_METRE);
        }

        @Test
        void pastTheEndOfTheRouteIsTheDistanceToTheEnd() {
            GeoPoint twoDegreesPastTheEnd = new GeoPoint(0, 12);

            assertThat(GreatCircle.distanceToSegmentKm(twoDegreesPastTheEnd, ROUTE_START, ROUTE_END))
                    .isCloseTo(2 * ONE_DEGREE_KM, ONE_METRE);
        }

        @Test
        void beforeTheStartOfTheRouteIsTheDistanceToTheStart() {
            GeoPoint threeDegreesBeforeTheStart = new GeoPoint(0, -3);

            assertThat(GreatCircle.distanceToSegmentKm(threeDegreesBeforeTheStart, ROUTE_START, ROUTE_END))
                    .isCloseTo(3 * ONE_DEGREE_KM, ONE_METRE);
        }

        @Test
        void diagonallyBeforeTheStartIsTheDistanceToTheStartNotThePerpendicular() {
            GeoPoint northWestOfTheStart = new GeoPoint(1, -1);

            // The perpendicular to the extended line would be about 111 km; the route itself is further away.
            assertThat(GreatCircle.distanceToSegmentKm(northWestOfTheStart, ROUTE_START, ROUTE_END))
                    .isCloseTo(157.24960, ONE_METRE);
        }

        @Test
        void doesNotDependOnTheDirectionOfTheRoute() {
            GeoPoint point = new GeoPoint(1, -1);

            assertThat(GreatCircle.distanceToSegmentKm(point, ROUTE_END, ROUTE_START))
                    .isCloseTo(GreatCircle.distanceToSegmentKm(point, ROUTE_START, ROUTE_END), within(1e-6));
        }

        @Test
        void aRouteThatStartsAndEndsAtTheSamePlaceIsTreatedAsThatPlace() {
            assertThat(GreatCircle.distanceToSegmentKm(SEATTLE, CHICO, CHICO))
                    .isCloseTo(GreatCircle.distanceKm(SEATTLE, CHICO), ONE_METRE);
        }

        @Test
        void matchesReferenceDistancesForARealRoute() {
            GeoPoint eastOfTheRoute = new GeoPoint(39.2, -121.2);
            GeoPoint southEastOfSacramento = new GeoPoint(38.0, -121.0);

            assertThat(GreatCircle.distanceToSegmentKm(eastOfTheRoute, CHICO, SACRAMENTO))
                    .isCloseTo(40.14437, ONE_METRE);
            assertThat(GreatCircle.distanceToSegmentKm(southEastOfSacramento, CHICO, SACRAMENTO))
                    .isCloseTo(77.74370, ONE_METRE);
            assertThat(GreatCircle.distanceToSegmentKm(SEATTLE, CHICO, SACRAMENTO))
                    .isCloseTo(876.85909, ONE_METRE);
        }

        @Test
        void rejectsNullArguments() {
            assertThatNullPointerException()
                    .isThrownBy(() -> GreatCircle.distanceToSegmentKm(null, ROUTE_START, ROUTE_END));
            assertThatNullPointerException()
                    .isThrownBy(() -> GreatCircle.distanceToSegmentKm(CHICO, null, ROUTE_END));
            assertThatNullPointerException()
                    .isThrownBy(() -> GreatCircle.distanceToSegmentKm(CHICO, ROUTE_START, null));
        }
    }

    /**
     * A great-circle route bends towards the nearer pole, so its box can reach past both ends.
     * Expected bulges were computed separately with Clairaut's relation: the highest latitude of
     * the great circle leaving latitude {@code φ} on bearing {@code θ} is
     * {@code acos(|sin θ cos φ|)}. For two ends at the same latitude it is at the midpoint, where
     * {@code tan φmax = tan φ / cos(Δλ / 2)}.
     */
    @Nested
    class BoundsOfARoute {

        private static final Offset<Double> TINY = within(1e-8);

        @Test
        void anEastWestRouteBulgesNorthInTheNorthernHemisphere() {
            // tan(40) / cos(5) gives 40.1075978 degrees at -120, halfway along.
            BoundingBox box = GreatCircle.boundsOf(new GeoPoint(40, -125), new GeoPoint(40, -115));

            assertThat(box.north()).isCloseTo(40.107597848325554, TINY);
            assertThat(box.south()).isEqualTo(40.0);
            assertThat(box.west()).isEqualTo(-125.0);
            assertThat(box.east()).isEqualTo(-115.0);
        }

        @Test
        void anEastWestRouteBulgesSouthInTheSouthernHemisphere() {
            BoundingBox box = GreatCircle.boundsOf(new GeoPoint(-40, 10), new GeoPoint(-40, 20));

            assertThat(box.south()).isCloseTo(-40.107597848325554, TINY);
            assertThat(box.north()).isEqualTo(-40.0);
        }

        @Test
        void theDirectionOfTravelMakesNoDifference() {
            BoundingBox box = GreatCircle.boundsOf(new GeoPoint(40, -115), new GeoPoint(40, -125));

            assertThat(box.north()).isCloseTo(40.107597848325554, TINY);
            assertThat(box.west()).isEqualTo(-125.0);
            assertThat(box.east()).isEqualTo(-115.0);
        }

        @Test
        void noBulgeWhenTheHighestPointOfTheCircleIsPastTheEnd() {
            // From (10, 0) towards (50, 60) the circle peaks at 52.14 degrees, but 77.3 degrees of arc
            // along, beyond the end at 63.3 degrees. So the route's highest point is its end.
            BoundingBox box = GreatCircle.boundsOf(new GeoPoint(10, 0), new GeoPoint(50, 60));

            assertThat(box).isEqualTo(new BoundingBox(10, 0, 50, 60));
        }

        @Test
        void aMostlyNorthSouthRouteIsJustItsEnds() {
            BoundingBox box = GreatCircle.boundsOf(CHICO, SACRAMENTO);

            assertThat(box).isEqualTo(new BoundingBox(38.5816, -121.8375, 39.7285, -121.4944));
        }

        @Test
        void aRouteWithNoLengthIsItsPlace() {
            assertThat(GreatCircle.boundsOf(CHICO, CHICO)).isEqualTo(BoundingBox.around(CHICO));
        }

        @Test
        void rejectsARouteWhoseShortestPathCrossesTheAntimeridian() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> GreatCircle.boundsOf(new GeoPoint(50, 170), new GeoPoint(50, -170)))
                    .withMessageContaining("antimeridian");
        }

        @Test
        void rejectsARouteBetweenOppositeMeridians() {
            // Half way round in longitude: the shortest path runs over a pole or crosses the antimeridian.
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> GreatCircle.boundsOf(new GeoPoint(80, -90), new GeoPoint(80, 90)));
        }

        @Test
        void rejectsNullArguments() {
            assertThatNullPointerException().isThrownBy(() -> GreatCircle.boundsOf(null, CHICO));
            assertThatNullPointerException().isThrownBy(() -> GreatCircle.boundsOf(CHICO, null));
        }
    }
}
