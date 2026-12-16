package io.github.samuelkritz.sparkpoint.observation;

/**
 * The kinds of observation that can be unavailable on their own. Fire detections and air quality
 * come from different data sources, and measured readings and forecasts are fetched separately, so
 * any one of them can fail while the others arrive.
 */
public enum ObservationKind {
    FIRE_DETECTIONS("fire detections", "were"),
    MEASURED_AIR_QUALITY("measured air quality", "was"),
    AIR_QUALITY_FORECASTS("air-quality forecasts", "were");

    private final String words;
    private final String was;

    ObservationKind(String words, String was) {
        this.words = words;
        this.was = was;
    }

    /** The kind as the user reads it, such as "fire detections". */
    public String words() {
        return words;
    }

    /** The sentence saying this kind was unavailable, such as "fire detections were unavailable". */
    public String wasUnavailable() {
        return words + " " + was + " unavailable";
    }
}
