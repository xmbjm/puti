package com.fongmi.android.tv.radio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Groups Radio Browser's community-maintained China state labels for navigation.
 * This is deliberately not presented as an authoritative administrative database.
 */
public final class RadioRegionDirectory {

    public static final String ALL = "all";
    public static final String OTHER = "other";
    public static final String TYPE_OTHER = "type:other";
    public static final String SELECTION_REQUIRED = "selection-required";
    private static final String PROVINCE_PREFIX = "province:";
    private static final String STATE_PREFIX = "state:";

    private static final List<Province> PROVINCES = new ArrayList<>();
    private static final Map<String, Set<String>> PROVINCE_BY_ALIAS = new LinkedHashMap<>();
    private static final Map<String, Set<String>> CITY_PROVINCE = new LinkedHashMap<>();

    static {
        province("beijing", "Beijing / 北京", "Beijing", "北京市", "北京");
        province("tianjin", "Tianjin / 天津", "Tianjin", "Tientsin", "天津市", "天津");
        province("hebei", "Hebei / 河北", "Hebei", "Hopei", "河北省", "河北");
        province("shanxi", "Shanxi / 山西", "Shanxi", "Shansi", "山西省", "山西");
        province("inner-mongolia", "Inner Mongolia / 内蒙古", "Inner Mongolia", "内蒙古自治区", "内蒙古");
        province("liaoning", "Liaoning / 辽宁", "Liaoning", "辽宁省", "辽宁");
        province("jilin", "Jilin / 吉林", "Jilin", "吉林省", "吉林");
        province("heilongjiang", "Heilongjiang / 黑龙江", "Heilongjiang", "黑龙江省", "黑龙江");
        province("shanghai", "Shanghai / 上海", "Shanghai", "Shanghai Direct Administered Municipality", "上海市", "上海");
        province("jiangsu", "Jiangsu / 江苏", "Jiangsu", "Kiangsu", "江苏省", "江苏");
        province("zhejiang", "Zhejiang / 浙江", "Zhejiang", "Chekiang", "浙江省", "浙江");
        province("anhui", "Anhui / 安徽", "Anhui", "Anhwei", "安徽省", "安徽");
        province("fujian", "Fujian / 福建", "Fujian", "Fukien", "福建省", "福建");
        province("jiangxi", "Jiangxi / 江西", "Jiangxi", "Kiangsi", "江西省", "江西");
        province("shandong", "Shandong / 山东", "Shandong", "Shantung", "山东省", "山东");
        province("henan", "Henan / 河南", "Henan", "Honan", "河南省", "河南");
        province("hubei", "Hubei / 湖北", "Hubei", "Hupei", "湖北省", "湖北");
        province("hunan", "Hunan / 湖南", "Hunan", "湖南省", "湖南");
        province("guangdong", "Guangdong / 广东", "Guangdong", "Kwangtung", "广东省", "广东");
        province("guangxi", "Guangxi / 广西", "Guangxi", "Kwangsi", "广西壮族自治区", "广西");
        province("hainan", "Hainan / 海南", "Hainan", "海南省", "海南");
        province("chongqing", "Chongqing / 重庆", "Chongqing", "Chungking", "重庆市", "重庆");
        province("sichuan", "Sichuan / 四川", "Sichuan", "Szechuan", "四川省", "四川");
        province("guizhou", "Guizhou / 贵州", "Guizhou", "Kweichow", "贵州省", "贵州");
        province("yunnan", "Yunnan / 云南", "Yunnan", "云南省", "云南");
        province("tibet", "Tibet / 西藏", "Tibet", "Xizang", "西藏自治区", "西藏");
        province("shaanxi", "Shaanxi / 陕西", "Shaanxi", "Shensi", "陕西省", "陕西");
        province("gansu", "Gansu / 甘肃", "Gansu", "Kansu", "甘肃省", "甘肃");
        province("qinghai", "Qinghai / 青海", "Qinghai", "Tsinghai", "青海省", "青海");
        province("ningxia", "Ningxia / 宁夏", "Ningxia", "Ningsia", "宁夏回族自治区", "宁夏");
        province("xinjiang", "Xinjiang / 新疆", "Xinjiang", "Sinkiang", "新疆维吾尔自治区", "新疆");
        province("hong-kong", "Hong Kong / 香港", "Hong Kong", "Hongkong", "香港特别行政区", "香港");
        province("macao", "Macao / 澳门", "Macao", "Macau", "澳门特别行政区", "澳门");
        province("taiwan", "Taiwan / 台湾", "Taiwan", "台湾");

        city("liaoning", "Dalian", "大连", "Shenyang", "沈阳");
        city("shandong", "Anqiu City", "Anqiu", "安丘市", "Qingdao", "青岛", "Jinan", "济南");
        city("jiangsu", "Nanjing", "南京", "Suzhou", "苏州", "Wuxi", "无锡");
        city("zhejiang", "Hangzhou", "杭州", "Ningbo", "宁波", "Wenzhou", "温州");
        city("fujian", "Fuzhou", "福州", "Xiamen", "厦门");
        city("henan", "Zhengzhou", "郑州");
        city("hubei", "Wuhan", "武汉");
        city("hunan", "Changsha", "长沙");
        city("guangdong", "Guangzhou", "广州", "Shenzhen", "深圳", "Dongguan", "东莞", "Foshan", "佛山");
        city("sichuan", "Chengdu", "成都");
        city("shaanxi", "Xi'an", "Xian", "西安");
        city("yunnan", "Kunming", "昆明");
        city("guizhou", "Guiyang", "贵阳");
        city("heilongjiang", "Harbin", "哈尔滨");
        city("jilin", "Changchun", "长春");
        city("liaoning", "Shenyang City", "沈阳市");
    }

    private RadioRegionDirectory() {
    }

    private static void province(String key, String label, String... aliases) {
        Province item = new Province(key, label);
        PROVINCES.add(item);
        for (String alias : aliases) addAlias(PROVINCE_BY_ALIAS, alias, item.key);
    }

    private static void city(String provinceKey, String... aliases) {
        for (String alias : aliases) addAlias(CITY_PROVINCE, alias, provinceKey);
    }

    private static void addAlias(Map<String, Set<String>> aliases, String alias, String provinceKey) {
        String key = normalize(alias);
        if (key.isEmpty()) return;
        Set<String> candidates = aliases.get(key);
        if (candidates == null) {
            candidates = new LinkedHashSet<>();
            aliases.put(key, candidates);
        }
        candidates.add(provinceKey);
    }

    public static List<RegionOption> buildProvinceOptions(List<RadioCategory> categories) {
        List<RegionOption> result = new ArrayList<>();
        for (Province province : PROVINCES) {
            List<RadioCategory> matching = new ArrayList<>();
            for (RadioCategory category : safe(categories)) {
                if (province.key.equals(provinceKeyFor(category.name))) matching.add(category);
            }
            if (matching.isEmpty()) continue;
            result.add(option(PROVINCE_PREFIX + province.key, province.label, matching));
        }
        sort(result);
        return result;
    }

    public static List<RegionOption> buildRegionsForProvince(List<RadioCategory> categories, String provinceKey) {
        List<RadioCategory> matching = new ArrayList<>();
        for (RadioCategory category : safe(categories)) {
            if (provinceKey != null && provinceKey.equals(provinceKeyFor(category.name))
                    && !isKnownProvinceState(category.name)) matching.add(category);
        }
        return exactStateOptions(matching);
    }

    public static List<RegionOption> buildOtherRegionOptions(List<RadioCategory> categories) {
        List<RadioCategory> matching = new ArrayList<>();
        for (RadioCategory category : safe(categories)) {
            if (provinceKeyFor(category.name) == null) matching.add(category);
        }
        return exactStateOptions(matching);
    }

    public static List<RegionOption> buildAllRegionOptions(List<RadioCategory> categories) {
        List<RegionOption> result = buildProvinceOptions(categories);
        result.addAll(buildOtherRegionOptions(categories));
        sort(result);
        return result;
    }

    /** Sum of the directory's reported counts; it is not a de-duplicated live station total. */
    public static int totalStationCount(List<RadioCategory> categories) {
        int count = 0;
        for (RadioCategory category : safe(categories)) count += stationCount(category == null ? null : category.stationCount);
        return count;
    }

    public static RegionOption buildOtherAggregate(List<RadioCategory> categories, String label) {
        List<RadioCategory> matching = new ArrayList<>();
        for (RadioCategory category : safe(categories)) {
            if (provinceKeyFor(category.name) == null) matching.add(category);
        }
        return option(TYPE_OTHER, label, matching);
    }

    public static RegionOption findOption(List<RadioCategory> categories, String key) {
        if (key == null) return null;
        if (key.startsWith(PROVINCE_PREFIX)) {
            String provinceKey = key.substring(PROVINCE_PREFIX.length());
            for (RegionOption item : buildProvinceOptions(categories)) if (key.equals(item.key)) return item;
            return null;
        }
        if (key.startsWith(STATE_PREFIX)) {
            String state = key.substring(STATE_PREFIX.length());
            for (RadioCategory item : safe(categories)) {
                if (state.equals(item.name == null ? "" : item.name.trim())) {
                    return option(key, item.getLabel(), Collections.singletonList(item));
                }
            }
        }
        if (TYPE_OTHER.equals(key)) return buildOtherAggregate(categories, "Other areas");
        return null;
    }

    public static List<RadioStation> filterOtherStations(List<RadioStation> stations, List<RadioCategory> categories) {
        Set<String> otherStates = new LinkedHashSet<>();
        for (RegionOption option : buildOtherRegionOptions(categories)) otherStates.addAll(option.stateNames);
        List<RadioStation> result = new ArrayList<>();
        if (stations == null) return result;
        for (RadioStation station : stations) {
            String state = station == null || station.state == null ? "" : station.state.trim();
            if (otherStates.contains(state)) result.add(station);
        }
        return result;
    }

    public static String provinceKeyFor(String state) {
        return resolveUniqueProvinceKey(state, PROVINCE_BY_ALIAS, CITY_PROVINCE);
    }

    public static boolean isKnownProvinceState(String state) {
        String key = normalize(state);
        Set<String> candidates = PROVINCE_BY_ALIAS.get(key);
        return candidates != null && candidates.size() == 1
                && candidates.iterator().next().equals(provinceKeyFor(state));
    }

    public static boolean hasCompleteBrowseSelection(String province, String region) {
        return isSelected(province) && isSelected(region);
    }

    public static String defaultRegionForProvince(String province, List<RadioCategory> categories) {
        if (!isSelected(province)) return SELECTION_REQUIRED;
        if (ALL.equals(province)) return ALL;
        if (OTHER.equals(province)) return TYPE_OTHER;
        RegionOption selected = findOption(categories, province);
        return selected == null ? SELECTION_REQUIRED : selected.key;
    }

    private static boolean isSelected(String value) {
        return value != null && !value.trim().isEmpty() && !SELECTION_REQUIRED.equals(value);
    }

    static String resolveUniqueProvinceKey(String state,
                                          Map<String, Set<String>> provinceAliases,
                                          Map<String, Set<String>> cityAliases) {
        String key = normalize(state);
        Set<String> candidates = new LinkedHashSet<>();
        Set<String> provinces = provinceAliases == null ? null : provinceAliases.get(key);
        Set<String> cities = cityAliases == null ? null : cityAliases.get(key);
        if (provinces != null) candidates.addAll(provinces);
        if (cities != null) candidates.addAll(cities);
        return candidates.size() == 1 ? candidates.iterator().next() : null;
    }

    private static List<RegionOption> exactStateOptions(List<RadioCategory> categories) {
        List<RegionOption> result = new ArrayList<>();
        for (RadioCategory category : categories) {
            String name = category == null || category.name == null ? "" : category.name.trim();
            if (name.isEmpty()) continue;
            result.add(option(STATE_PREFIX + name, name, Collections.singletonList(category)));
        }
        sort(result);
        return result;
    }

    private static RegionOption option(String key, String name, List<RadioCategory> categories) {
        int count = 0;
        Set<String> states = new LinkedHashSet<>();
        for (RadioCategory category : categories) {
            if (category == null) continue;
            count += stationCount(category.stationCount);
            if (category.name != null && !category.name.trim().isEmpty()) states.add(category.name.trim());
        }
        String label = count > 0 ? name + " (" + count + ")" : name;
        return new RegionOption(key, label, count, new ArrayList<>(states));
    }

    private static void sort(List<RegionOption> options) {
        options.sort(Comparator.comparingInt((RegionOption item) -> item.stationCount).reversed()
                .thenComparing(item -> item.label.toLowerCase(Locale.ROOT)));
    }

    private static int stationCount(String value) {
        try {
            return Math.max(0, Integer.parseInt(value == null ? "0" : value.trim()));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static List<RadioCategory> safe(List<RadioCategory> categories) {
        return categories == null ? Collections.emptyList() : categories;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static final class RegionOption {
        public final String key;
        public final String label;
        public final int stationCount;
        public final List<String> stateNames;

        RegionOption(String key, String label, int stationCount, List<String> stateNames) {
            this.key = key;
            this.label = label;
            this.stationCount = stationCount;
            this.stateNames = Collections.unmodifiableList(new ArrayList<>(stateNames));
        }
    }

    private static final class Province {
        final String key;
        final String label;

        Province(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }
}
