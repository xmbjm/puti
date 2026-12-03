package com.fongmi.android.tv.radio;

import com.google.gson.annotations.SerializedName;

public class RadioCategory {

    @SerializedName("name")
    public String name = "";

    @SerializedName("stationcount")
    public String stationCount = "0";

    @SerializedName("countrycode")
    public String countryCode = "";

    public String getLabel() {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) return "";
        try {
            int count = Integer.parseInt(stationCount == null ? "0" : stationCount);
            return count > 0 ? value + " (" + count + ")" : value;
        } catch (NumberFormatException ignored) {
            return value;
        }
    }
}
