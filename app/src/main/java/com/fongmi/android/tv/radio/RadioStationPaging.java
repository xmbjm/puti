package com.fongmi.android.tv.radio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Scroll-trigger and state-filter policy for offset-paged radio station lists. */
public final class RadioStationPaging {

    public static final int PREFETCH_DISTANCE = 24;

    public interface RegionPageLoader {
        RadioStationPage load(String state, int limit, int offset) throws Exception;
    }

    private RadioStationPaging() {
    }

    public static boolean shouldPrefetchMore(int lastVisiblePosition, int itemCount,
                                              boolean hasMore, boolean loading) {
        if (!hasMore || loading || itemCount <= 0) return false;
        int triggerPosition = Math.max(0, itemCount - PREFETCH_DISTANCE);
        return lastVisiblePosition >= triggerPosition;
    }

    public static boolean hasNextPage(RadioStationPage page, int requestedOffset) {
        return page != null && page.hasMore && page.nextOffset > Math.max(0, requestedOffset);
    }

    /** Continue walking raw API offsets when a fetched page added no new UUIDs. */
    public static boolean shouldContinueAfterNoNewStations(int appendedCount, boolean hasMore,
                                                           int requestedOffset, int nextOffset) {
        return appendedCount == 0 && hasMore && nextOffset > Math.max(0, requestedOffset);
    }

    /** Loads one province/city page by its explicit state labels and merges UUID duplicates. */
    public static RadioStationPage loadRegionPage(List<String> states, int limit, int offset,
                                                   RegionPageLoader loader) throws Exception {
        int pageOffset = Math.max(0, offset);
        Map<String, RadioStation> unique = new LinkedHashMap<>();
        int nextOffset = pageOffset;
        boolean more = false;
        if (states != null && loader != null) {
            for (String state : states) {
                if (state == null || state.trim().isEmpty()) continue;
                String expectedState = state.trim();
                RadioStationPage page = loader.load(expectedState, limit, pageOffset);
                if (page == null) continue;
                for (RadioStation station : page.stations) {
                    if (station == null || station.stationUuid == null || station.stationUuid.trim().isEmpty()) continue;
                    if (station.state == null || !expectedState.equalsIgnoreCase(station.state.trim())) continue;
                    unique.put(station.stationUuid, station);
                }
                more |= hasNextPage(page, pageOffset);
                nextOffset = Math.max(nextOffset, page.nextOffset);
            }
        }
        return new RadioStationPage(new ArrayList<>(unique.values()), nextOffset,
                more && nextOffset > pageOffset);
    }

    /** Filters a raw China page into the explicit-alias unknown/ambiguous state bucket. */
    public static RadioStationPage filterOtherPage(RadioStationPage rawPage, int requestedOffset) {
        if (rawPage == null) return new RadioStationPage(null, Math.max(0, requestedOffset), false);
        Map<String, RadioStation> unique = new LinkedHashMap<>();
        for (RadioStation station : rawPage.stations) {
            if (station == null || station.stationUuid == null || station.stationUuid.trim().isEmpty()) continue;
            if (RadioRegionDirectory.provinceKeyFor(station.state) == null) {
                unique.put(station.stationUuid, station);
            }
        }
        return new RadioStationPage(new ArrayList<>(unique.values()), rawPage.nextOffset,
                hasNextPage(rawPage, requestedOffset));
    }
}
