package com.fongmi.android.tv.radio;

public final class RadioFilter {

    private final String value;
    private final String label;

    public RadioFilter(String value, String label) {
        this.value = value == null ? "" : value;
        this.label = label == null ? "" : label;
    }

    public String getValue() {
        return value;
    }

    @Override
    public String toString() {
        return label;
    }
}
