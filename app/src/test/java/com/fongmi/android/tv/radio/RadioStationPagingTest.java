package com.fongmi.android.tv.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class RadioStationPagingTest {

    @Test
    public void prefetchesBeforeListEndBeyondTheFirstTwoPages() {
        assertFalse(RadioStationPaging.shouldPrefetchMore(215, 240, true, false));
        assertTrue(RadioStationPaging.shouldPrefetchMore(216, 240, true, false));
        assertTrue(RadioStationPaging.shouldPrefetchMore(336, 360, true, false));
    }

    @Test
    public void doesNotPrefetchWhenFinishedLoadingOrEmpty() {
        assertFalse(RadioStationPaging.shouldPrefetchMore(239, 240, false, false));
        assertFalse(RadioStationPaging.shouldPrefetchMore(239, 240, true, true));
        assertFalse(RadioStationPaging.shouldPrefetchMore(-1, 0, true, false));
    }

    @Test
    public void provinceSelectionDefaultsToAllStationsAndCitySelectionRemainsOptional() {
        List<RadioCategory> categories = Arrays.asList(category("Guangdong", 8), category("Guangzhou", 3));
        assertFalse(RadioRegionDirectory.hasCompleteBrowseSelection(
                RadioRegionDirectory.SELECTION_REQUIRED, RadioRegionDirectory.SELECTION_REQUIRED));
        assertFalse(RadioRegionDirectory.hasCompleteBrowseSelection(
                "province:guangdong", RadioRegionDirectory.SELECTION_REQUIRED));
        assertEquals("province:guangdong",
                RadioRegionDirectory.defaultRegionForProvince("province:guangdong", categories));
        assertTrue(RadioRegionDirectory.hasCompleteBrowseSelection(
                "province:guangdong",
                RadioRegionDirectory.defaultRegionForProvince("province:guangdong", categories)));
        assertEquals(RadioRegionDirectory.ALL,
                RadioRegionDirectory.defaultRegionForProvince(RadioRegionDirectory.ALL, categories));
        assertTrue(RadioRegionDirectory.hasCompleteBrowseSelection(
                RadioRegionDirectory.ALL, RadioRegionDirectory.ALL));
    }

    @Test
    public void offsetPagingExposesAllAdvertisedPagesPastTheFirst120Stations() {
        int offset = 0;
        int totalStations = 0;
        for (int pageIndex = 0; pageIndex < 5; pageIndex++) {
            List<RadioStation> stations = new ArrayList<>();
            for (int item = 0; item < 120; item++) {
                stations.add(station("station-" + (offset + item), "Guangzhou"));
            }
            int nextOffset = offset + stations.size();
            RadioStationPage page = page(stations, nextOffset, pageIndex < 4);
            assertEquals(offset + 120, page.nextOffset);
            assertEquals(pageIndex < 4, RadioStationPaging.hasNextPage(page, offset));
            totalStations += page.stations.size();
            offset = page.nextOffset;
        }
        assertEquals(600, totalStations);
        assertEquals(600, offset);
    }

    @Test
    public void provinceAggregationAndCitySelectionUseExplicitStateLabelsAndDeduplicateUuids() throws Exception {
        List<RadioCategory> categories = Arrays.asList(
                category("Guangdong", 8), category("Guangzhou", 3),
                category("Shenzhen", 2), category("Community Label", 7));
        RadioRegionDirectory.RegionOption guangdong = find(
                RadioRegionDirectory.buildProvinceOptions(categories), "province:guangdong");
        List<String> queriedStates = new ArrayList<>();

        RadioStationPage provincePage = RadioStationPaging.loadRegionPage(
                guangdong.stateNames, 120, 0, (state, limit, offset) -> {
                    queriedStates.add(state);
                    if ("Guangdong".equals(state)) {
                        return page(Arrays.asList(station("shared", "Guangdong"), station("wrong", "Elsewhere")), offset + 120, true);
                    }
                    if ("Guangzhou".equals(state)) {
                        return page(Arrays.asList(station("shared", "Guangzhou"), station("city", "Guangzhou")), offset + 120, true);
                    }
                    return page(Collections.singletonList(station("shenzhen", "Shenzhen")), offset + 120, true);
                });

        assertEquals(guangdong.stateNames, queriedStates);
        assertEquals(Arrays.asList("shared", "city", "shenzhen"), stationIds(provincePage.stations));
        assertEquals(120, provincePage.nextOffset);
        assertTrue(RadioStationPaging.hasNextPage(provincePage, 0));

        RadioRegionDirectory.RegionOption guangzhou = find(
                RadioRegionDirectory.buildRegionsForProvince(categories, "guangdong"), "state:Guangzhou");
        queriedStates.clear();
        RadioStationPage cityPage = RadioStationPaging.loadRegionPage(
                guangzhou.stateNames, 120, 0, (state, limit, offset) -> {
                    queriedStates.add(state);
                    return page(Arrays.asList(station("city-only", "Guangzhou"), station("wrong-city", "Shenzhen")), 4, false);
                });

        assertEquals(Collections.singletonList("Guangzhou"), queriedStates);
        assertEquals(Collections.singletonList("city-only"), stationIds(cityPage.stations));
        assertFalse(RadioStationPaging.hasNextPage(cityPage, 0));
    }

    @Test
    public void unclassifiedBucketUsesOnlyStateMetadataAndIncludesUnknownOrMissingState() {
        RadioStation stateUnknown = station("unknown", "Unmapped label");
        stateUnknown.name = "Guangzhou News";
        stateUnknown.url = "https://guangdong.example/radio";
        stateUnknown.tags = "Guangdong";
        RadioStation stateKnown = station("known", "Guangzhou");
        stateKnown.name = "Unrelated name";
        stateKnown.url = "https://unknown.example/radio";
        stateKnown.tags = "unknown";
        RadioStation missingState = station("missing", "");
        RadioStation duplicateUnknown = station("unknown", "Another unknown");
        RadioStationPage raw = page(Arrays.asList(stateUnknown, stateKnown, missingState, duplicateUnknown), 120, true);

        RadioStationPage other = RadioStationPaging.filterOtherPage(raw, 0);

        assertEquals(Arrays.asList("unknown", "missing"), stationIds(other.stations));
        assertEquals(120, other.nextOffset);
        assertTrue(RadioStationPaging.hasNextPage(other, 0));
    }

    @Test
    public void keepsPagingPastEightDuplicateOnlyPagesWhileOffsetAdvances() {
        Set<String> seen = new HashSet<>();
        int offset = 0;
        int requests = 0;
        for (int pageIndex = 0; pageIndex < 12; pageIndex++) {
            String uuid = pageIndex < 11 ? "duplicate-uuid" : "new-uuid";
            int appendedCount = seen.add(uuid) ? 1 : 0;
            boolean hasMore = pageIndex < 11;
            int nextOffset = offset + 120;

            assertEquals(pageIndex == 0 || pageIndex == 11, !RadioStationPaging.shouldContinueAfterNoNewStations(
                    appendedCount, hasMore, offset, nextOffset));
            assertEquals(hasMore, RadioStationPaging.hasNextPage(page(
                    Collections.singletonList(station(uuid, "Guangzhou")), nextOffset, hasMore), offset));
            offset = nextOffset;
            requests++;
        }

        assertEquals(12, requests);
        assertEquals(1440, offset);
    }

    @Test
    public void stopsWhenOffsetDoesNotAdvanceEvenIfServerClaimsMore() {
        RadioStationPage stalled = page(Collections.singletonList(station("duplicate", "Guangzhou")), 120, true);
        assertFalse(RadioStationPaging.hasNextPage(stalled, 120));
        assertFalse(RadioStationPaging.shouldContinueAfterNoNewStations(0, true, 120, 120));
    }

    private static RadioCategory category(String name, int count) {
        RadioCategory result = new RadioCategory();
        result.name = name;
        result.stationCount = String.valueOf(count);
        result.countryCode = "CN";
        return result;
    }

    private static RadioRegionDirectory.RegionOption find(
            List<RadioRegionDirectory.RegionOption> options, String key) {
        for (RadioRegionDirectory.RegionOption option : options) if (key.equals(option.key)) return option;
        throw new AssertionError("Missing region option: " + key);
    }

    private static RadioStationPage page(List<RadioStation> stations, int nextOffset, boolean hasMore) {
        return new RadioStationPage(stations, nextOffset, hasMore);
    }

    private static RadioStation station(String uuid, String state) {
        RadioStation result = new RadioStation();
        result.stationUuid = uuid;
        result.state = state;
        result.name = "Station " + uuid;
        return result;
    }

    private static List<String> stationIds(List<RadioStation> stations) {
        List<String> result = new ArrayList<>();
        for (RadioStation station : stations) result.add(station.stationUuid);
        return result;
    }
}
