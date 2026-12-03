package com.fongmi.android.tv.radio;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RadioDirectoryNavigationContractTest {

    @Test
    public void domesticDirectoryShowsProvinceStationsImmediatelyAndKeepsCityFilter() throws Exception {
        String activity = read("app", "src", "main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "RadioActivity.java");
        String labels = read("app", "src", "main", "res", "values-zh-rCN", "strings_radio.xml");

        assertTrue(activity.contains("return value == CATEGORY_CHINA_DIRECTORY || value == CATEGORY_CHINA_REGION;"));
        assertTrue(activity.contains("binding.regionRow.setVisibility(isRegionCategory(category) && !showingFavorites ? View.VISIBLE : View.GONE)"));
        assertTrue(activity.contains("hasCompleteBrowseSelection(province, region)"));
        assertTrue(activity.contains("defaultRegionForProvince(selected, chinaRegions)"));
        assertTrue(activity.contains("updateRegionOptions(false)"));
        assertTrue(activity.contains("buildRegionsForProvince(chinaRegions, provinceKey)"));
        assertTrue(activity.contains("radio_choose_province_prompt"));
        assertTrue(activity.contains("radio_choose_region_prompt"));
        assertTrue(activity.contains("case CATEGORY_CHINA_DIRECTORY:\n            case CATEGORY_CHINA_REGION:\n                return fetchRegionPage(request, offset);"));
        assertTrue(labels.contains("name=\"radio_category_china_directory\">国内目录</string>"));
        assertTrue(labels.contains("radio_choose_province_prompt"));
        assertTrue(labels.contains("radio_choose_region_prompt"));
    }

    @Test
    public void stationListContinuesByOffsetOnScrollOrAnExplicitTap() throws Exception {
        String activity = read("app", "src", "main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "RadioActivity.java");
        String english = read("app", "src", "main", "res", "values", "strings_radio.xml");
        String simplified = read("app", "src", "main", "res", "values-zh-rCN", "strings_radio.xml");

        assertTrue(activity.contains("binding.status.setOnClickListener(view -> loadNextStationPage())"));
        assertTrue(activity.contains("RadioStationPaging.shouldPrefetchMore("));
        assertTrue(activity.contains("final int offset = append ? nextStationOffset : 0;"));
        assertTrue(activity.contains("nextStationOffset = result.nextOffset;"));
        assertFalse(activity.contains("case CATEGORY_CHINA_DIRECTORY:\n                return client.searchStationsPage"));
        assertTrue(english.contains("Tap to load next page"));
        assertTrue(simplified.contains("点击加载下一页"));
    }

    private static String read(String... parts) throws IOException {
        Path root = Path.of(".");
        if (!Files.exists(root.resolve("app").resolve("build.gradle"))) root = root.resolve("..");
        Path path = root;
        for (String part : parts) path = path.resolve(part);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
