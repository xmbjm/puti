package com.fongmi.android.tv.radio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One offset-based API page. nextOffset is based on raw API rows, not locally filtered rows. */
public final class RadioStationPage {

    public final List<RadioStation> stations;
    public final int nextOffset;
    public final boolean hasMore;

    public RadioStationPage(List<RadioStation> stations, int nextOffset, boolean hasMore) {
        this.stations = stations == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(stations));
        this.nextOffset = Math.max(0, nextOffset);
        this.hasMore = hasMore;
    }
}
