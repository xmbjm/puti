package com.fongmi.android.tv.radio;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;

/** A station returned by Radio Browser. Stream URLs are transient and are not persisted as favorites. */
public class RadioStation {

    @SerializedName("stationuuid")
    public String stationUuid = "";

    @SerializedName("favicon")
    public String favicon = "";

    @SerializedName("name")
    public String name = "";

    @SerializedName("url")
    public String url = "";

    @SerializedName("url_resolved")
    public String urlResolved = "";

    @SerializedName("country")
    public String country = "";

    @SerializedName("countrycode")
    public String countryCode = "";

    @SerializedName("state")
    public String state = "";

    @SerializedName("language")
    public String language = "";

    @SerializedName("tags")
    public String tags = "";

    @SerializedName("codec")
    public String codec = "";

    @SerializedName("bitrate")
    public int bitrate;

    public String getDisplayName() {
        String value = name == null ? "" : name.trim();
        return value.isEmpty() ? "Unknown radio station" : value;
    }

    public String getSubtitle() {
        List<String> values = new ArrayList<>();
        add(values, country);
        add(values, state);
        add(values, language);
        add(values, codec);
        if (bitrate > 0) values.add(bitrate + " kbps");
        return String.join(" · ", values);
    }

    public String getPlaybackFallbackUrl() {
        String resolved = urlResolved == null ? "" : urlResolved.trim();
        if (!resolved.isEmpty()) return resolved;
        return url == null ? "" : url.trim();
    }

    private static void add(List<String> values, String value) {
        if (value != null && !value.trim().isEmpty()) values.add(value.trim());
    }
}
