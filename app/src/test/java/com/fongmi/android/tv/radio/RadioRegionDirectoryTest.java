package com.fongmi.android.tv.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class RadioRegionDirectoryTest {

    @Test
    public void groupsKnownProvinceAliasesAndMappedCitiesWithReportedCounts() {
        List<RadioCategory> categories = Arrays.asList(
                category("Guangdong", 20),
                category("Guangzhou", 5),
                category("Anhui", 4),
                category("Anhwei", 3),
                category("Music", 2));

        List<RadioRegionDirectory.RegionOption> provinces = RadioRegionDirectory.buildProvinceOptions(categories);
        RadioRegionDirectory.RegionOption guangdong = find(provinces, "province:guangdong");
        RadioRegionDirectory.RegionOption anhui = find(provinces, "province:anhui");

        assertEquals(25, guangdong.stationCount);
        assertEquals(7, anhui.stationCount);
        assertEquals(34, RadioRegionDirectory.totalStationCount(categories));
    }

    @Test
    public void provinceChildrenShowMappedCitiesWithoutRepeatingProvinceLabels() {
        List<RadioCategory> categories = Arrays.asList(
                category("Guangdong", 20),
                category("Guangzhou", 5),
                category("Shenzhen", 3),
                category("Music", 2));

        List<RadioRegionDirectory.RegionOption> cities =
                RadioRegionDirectory.buildRegionsForProvince(categories, "guangdong");

        assertEquals(2, cities.size());
        assertEquals("state:Guangzhou", cities.get(0).key);
        assertEquals(5, cities.get(0).stationCount);
        assertEquals("state:Shenzhen", cities.get(1).key);
        assertFalse(contains(cities, "state:Guangdong"));
        assertTrue(contains(RadioRegionDirectory.buildOtherRegionOptions(categories), "state:Music"));
    }

    @Test
    public void conflictingProvinceAndCityAliasesResolveToUnclassified() {
        Map<String, Set<String>> provinceAliases = new LinkedHashMap<>();
        Map<String, Set<String>> cityAliases = new LinkedHashMap<>();
        provinceAliases.put("shared", new LinkedHashSet<>(Arrays.asList("beijing", "tianjin")));
        cityAliases.put("cross-conflict", new LinkedHashSet<>(Collections.singletonList("guangdong")));
        provinceAliases.put("cross-conflict", new LinkedHashSet<>(Collections.singletonList("beijing")));

        assertNull(RadioRegionDirectory.resolveUniqueProvinceKey(" Shared ", provinceAliases, cityAliases));
        assertNull(RadioRegionDirectory.resolveUniqueProvinceKey("cross-conflict", provinceAliases, cityAliases));
        assertEquals("guangdong", RadioRegionDirectory.resolveUniqueProvinceKey(
                "guangzhou", Collections.emptyMap(), Collections.singletonMap(
                        "guangzhou", Collections.singleton("guangdong"))));
    }

    @Test
    public void unknownStatesStayInOtherAndOnlyProvinceLabelsCountAsProvinceStates() {
        List<RadioCategory> categories = Arrays.asList(
                category("Guangdong", 20),
                category("Guangzhou", 5),
                category("Community Label", 3));

        assertEquals("guangdong", RadioRegionDirectory.provinceKeyFor(" Guangzhou "));
        assertNull(RadioRegionDirectory.provinceKeyFor("Community Label"));
        assertTrue(RadioRegionDirectory.isKnownProvinceState("Guangdong"));
        assertFalse(RadioRegionDirectory.isKnownProvinceState("Guangzhou"));
        assertTrue(contains(RadioRegionDirectory.buildOtherRegionOptions(categories), "state:Community Label"));
    }

    private static RadioCategory category(String name, int count) {
        RadioCategory result = new RadioCategory();
        result.name = name;
        result.stationCount = String.valueOf(count);
        result.countryCode = "CN";
        return result;
    }

    private static RadioRegionDirectory.RegionOption find(List<RadioRegionDirectory.RegionOption> options, String key) {
        for (RadioRegionDirectory.RegionOption option : options) if (key.equals(option.key)) return option;
        throw new AssertionError("Missing region option: " + key);
    }

    private static boolean contains(List<RadioRegionDirectory.RegionOption> options, String key) {
        for (RadioRegionDirectory.RegionOption option : options) if (key.equals(option.key)) return true;
        return false;
    }
}
