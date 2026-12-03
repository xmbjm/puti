package com.fongmi.android.tv.radio;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Radio Browser API access with dynamic mirror discovery and failover. */
public final class RadioBrowserClient {

    private static final String DISCOVERY_HOST = "all.api.radio-browser.info";
    private static final String USER_AGENT = "WebHTV/5.6.0 (Android)";
    private static final int DEFAULT_LIMIT = 50;
    private static final int CATEGORY_PAGE_SIZE = 200;
    private static final int MAX_INTERNATIONAL_PAGES = 20;
    private static final Type STATION_LIST_TYPE = new TypeToken<List<RadioStation>>() {}.getType();
    private static final Type CATEGORY_LIST_TYPE = new TypeToken<List<RadioCategory>>() {}.getType();
    private static final Gson GSON = new Gson();
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build();
    private static final RadioBrowserClient INSTANCE = new RadioBrowserClient(HTTP, new DnsServerProvider(HTTP), true);

    private final OkHttpClient client;
    private final ServerProvider serverProvider;
    private final boolean shuffleServers;
    private final Random random = new Random();

    public interface ServerProvider {
        List<String> getServers() throws IOException;

        default void invalidate() {
        }
    }

    public static RadioBrowserClient get() {
        return INSTANCE;
    }

    public RadioBrowserClient(OkHttpClient client, ServerProvider serverProvider, boolean shuffleServers) {
        this.client = client;
        this.serverProvider = serverProvider;
        this.shuffleServers = shuffleServers;
    }

    public List<RadioStation> searchStations(String query, String countryCode, String tag, int limit) throws IOException {
        return searchStations(query, countryCode, "", tag, limit);
    }

    /** Search stations, optionally narrowed to a Radio Browser state/region. */
    public List<RadioStation> searchStations(String query, String countryCode, String state, String tag, int limit) throws IOException {
        return searchStationsPage(query, countryCode, state, tag, limit, 0).stations;
    }

    /** One station page. The next offset counts raw API rows before client-side filtering. */
    public RadioStationPage searchStationsPage(String query, String countryCode, String state, String tag, int limit, int offset) throws IOException {
        int pageSize = clamp(limit, 1, 200, DEFAULT_LIMIT);
        int pageOffset = Math.max(0, offset);
        Map<String, String> parameters = new LinkedHashMap<>();
        addIfNotBlank(parameters, "name", query);
        addIfNotBlank(parameters, "countrycode", normalizeCountryCode(countryCode));
        addIfNotBlank(parameters, "state", state);
        if (hasText(state)) parameters.put("stateExact", "true");
        addIfNotBlank(parameters, "tag", tag);
        parameters.put("order", "clickcount");
        parameters.put("reverse", "true");
        parameters.put("hidebroken", "true");
        parameters.put("offset", String.valueOf(pageOffset));
        parameters.put("limit", String.valueOf(pageSize));
        String json = request("json/stations/search", parameters);
        List<RadioStation> rawStations = GSON.fromJson(json, STATION_LIST_TYPE);
        if (rawStations == null) rawStations = Collections.emptyList();
        List<RadioStation> filtered = new ArrayList<>();
        String expectedCountry = normalizeCountryCode(countryCode);
        String expectedState = state == null ? "" : state.trim();
        for (RadioStation station : rawStations) {
            if (station == null) continue;
            if (hasText(countryCode) && !isCountry(station, expectedCountry)) continue;
            if (hasText(state) && !expectedState.equalsIgnoreCase(station.state == null ? "" : station.state.trim())) continue;
            filtered.add(station);
        }
        return new RadioStationPage(filtered, pageOffset + rawStations.size(), rawStations.size() == pageSize);
    }

    public RadioStationPage getGlobalPopularPage(int limit, int offset) throws IOException {
        return searchStationsPage("", "", "", "", limit, offset);
    }

    public RadioStationPage getChinaPopularPage(int limit, int offset) throws IOException {
        return searchStationsPage("", "CN", "", "", limit, offset);
    }

    public RadioStationPage getInternationalPopularPage(int limit, int offset) throws IOException {
        return getInternationalPage("", "", limit, offset);
    }

    /** International page; China and unknown-country rows are filtered locally, offsets remain raw. */
    public RadioStationPage getInternationalPage(String query, String tag, int limit, int offset) throws IOException {
        RadioStationPage raw = searchStationsPage(query, "", "", tag, limit, offset);
        List<RadioStation> filtered = new ArrayList<>();
        for (RadioStation station : raw.stations) {
            if (station != null && hasText(station.countryCode) && !isCountry(station, "CN")) filtered.add(station);
        }
        return new RadioStationPage(filtered, raw.nextOffset, raw.hasMore);
    }

    /** Globally popular stations, ordered by the API click counter. */
    public List<RadioStation> getGlobalPopularStations(int limit) throws IOException {
        return popularStations("", limit, 0);
    }

    /** Compatibility-friendly name for the global popular directory. */
    public List<RadioStation> getPopularStations(int limit) throws IOException {
        return getGlobalPopularStations(limit);
    }

    /** Popular stations in China (country code is deliberately sent to the API). */
    public List<RadioStation> getChinaPopularStations(int limit) throws IOException {
        return filterByCountry(popularStations("CN", limit, 0), "CN");
    }

    /** Popular international stations, excluding CN locally because the API has no exclude filter. */
    public List<RadioStation> getInternationalPopularStations(int limit) throws IOException {
        int wanted = clamp(limit, 1, 200, DEFAULT_LIMIT);
        List<RadioStation> result = new ArrayList<>();
        int offset = 0;
        int pageSize = wanted;
        int pages = 0;
        while (result.size() < wanted && pages++ < MAX_INTERNATIONAL_PAGES) {
            List<RadioStation> page = popularStations("", pageSize, offset);
            if (page.isEmpty()) break;
            for (RadioStation station : page) {
                if (station != null && hasText(station.countryCode) && !isCountry(station, "CN")) result.add(station);
                if (result.size() == wanted) break;
            }
            if (page.size() < pageSize) break;
            offset += pageSize;
        }
        return result;
    }

    /** Search station names across countries, then exclude China and records with unknown countries locally. */
    public List<RadioStation> searchInternationalStations(String query, String tag, int limit) throws IOException {
        int wanted = clamp(limit, 1, 200, DEFAULT_LIMIT);
        List<RadioStation> result = new ArrayList<>();
        int offset = 0;
        int pages = 0;
        while (result.size() < wanted && pages++ < MAX_INTERNATIONAL_PAGES) {
            Map<String, String> parameters = new LinkedHashMap<>();
            addIfNotBlank(parameters, "name", query);
            addIfNotBlank(parameters, "tag", tag);
            parameters.put("order", "clickcount");
            parameters.put("reverse", "true");
            parameters.put("hidebroken", "true");
            parameters.put("offset", String.valueOf(offset));
            parameters.put("limit", String.valueOf(wanted));
            List<RadioStation> page = GSON.fromJson(request("json/stations/search", parameters), STATION_LIST_TYPE);
            if (page == null || page.isEmpty()) break;
            for (RadioStation station : page) {
                if (station != null && hasText(station.countryCode) && !isCountry(station, "CN")) result.add(station);
                if (result.size() == wanted) break;
            }
            if (page.size() < wanted) break;
            offset += wanted;
        }
        return result;
    }

    /** Alias for callers that use the shorter international naming. */
    public List<RadioStation> getInternationalPopular(int limit) throws IOException {
        return getInternationalPopularStations(limit);
    }

    /** State/region directory. The country filter is verified client-side. */
    public List<RadioCategory> getStates(String countryCode) throws IOException {
        String normalized = normalizeCountryCode(countryCode);
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("order", "stationcount");
        parameters.put("reverse", "true");
        parameters.put("hidebroken", "true");
        String path = "json/states";
        if ("CN".equals(normalized)) path = "json/states/China/";
        List<RadioCategory> states = fetchAllCategories(path, parameters);
        if (normalized.isEmpty()) return states;
        List<RadioCategory> filtered = new ArrayList<>();
        for (RadioCategory state : states) {
            if (state != null) {
                String stateCountry = normalizeCountryCode(state.countryCode);
                if (stateCountry.isEmpty() || normalized.equals(stateCountry)) filtered.add(state);
            }
        }
        return filtered;
    }

    /** Convenience method for the domestic directory. */
    public List<RadioCategory> getChinaStates() throws IOException {
        return getStates("CN");
    }

    private List<RadioStation> popularStations(String countryCode, int limit, int offset) throws IOException {
        Map<String, String> parameters = new LinkedHashMap<>();
        addIfNotBlank(parameters, "countrycode", countryCode);
        parameters.put("order", "clickcount");
        parameters.put("reverse", "true");
        parameters.put("hidebroken", "true");
        parameters.put("offset", String.valueOf(Math.max(0, offset)));
        parameters.put("limit", String.valueOf(clamp(limit, 1, 200, DEFAULT_LIMIT)));
        List<RadioStation> stations = GSON.fromJson(request("json/stations/search", parameters), STATION_LIST_TYPE);
        return stations == null ? Collections.emptyList() : stations;
    }

    private static boolean isCountry(RadioStation station, String countryCode) {
        return station != null && countryCode.equals(normalizeCountryCode(station.countryCode));
    }

    private static List<RadioStation> filterByCountry(List<RadioStation> stations, String countryCode) {
        List<RadioStation> filtered = new ArrayList<>();
        for (RadioStation station : stations) {
            if (isCountry(station, countryCode)) filtered.add(station);
        }
        return filtered;
    }

    public List<RadioCategory> getCountryCodes() throws IOException {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("order", "stationcount");
        parameters.put("reverse", "true");
        parameters.put("hidebroken", "true");
        return fetchAllCategories("json/countrycodes", parameters);
    }

    public List<RadioCategory> getTags() throws IOException {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("order", "stationcount");
        parameters.put("reverse", "true");
        parameters.put("hidebroken", "true");
        return fetchAllCategories("json/tags", parameters);
    }

    /** Call for every playback so the API can count the click and return the current URL. */
    public String resolvePlayUrl(String stationUuid) throws IOException {
        if (stationUuid == null || stationUuid.trim().isEmpty()) throw new IOException("Missing station UUID");
        String json = request("json/url/" + stationUuid.trim(), Collections.emptyMap());
        PlayUrl result = GSON.fromJson(json, PlayUrl.class);
        String url = result == null || result.url == null ? "" : result.url.trim();
        if (url.isEmpty()) throw new IOException("Radio Browser did not return a playable URL");
        return url;
    }

    private List<RadioCategory> categories(String json) {
        List<RadioCategory> categories = GSON.fromJson(json, CATEGORY_LIST_TYPE);
        return categories == null ? Collections.emptyList() : categories;
    }

    private List<RadioCategory> fetchAllCategories(String path, Map<String, String> baseParameters) throws IOException {
        List<RadioCategory> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int offset = 0;
        while (true) {
            Map<String, String> parameters = new LinkedHashMap<>(baseParameters);
            parameters.put("offset", String.valueOf(offset));
            parameters.put("limit", String.valueOf(CATEGORY_PAGE_SIZE));
            List<RadioCategory> page = categories(request(path, parameters));
            if (page.isEmpty()) break;
            int added = 0;
            for (RadioCategory category : page) {
                if (category == null || !hasText(category.name)) continue;
                String key = normalizeCountryCode(category.countryCode) + "|" + category.name.trim().toLowerCase(Locale.ROOT);
                if (seen.add(key)) {
                    result.add(category);
                    added++;
                }
            }
            offset += page.size();
            if (page.size() < CATEGORY_PAGE_SIZE || added == 0) break;
        }
        return result;
    }

    private String request(String path, Map<String, String> parameters) throws IOException {
        IOException lastFailure = null;
        for (int discoveryAttempt = 0; discoveryAttempt < 2; discoveryAttempt++) {
            List<String> servers;
            try {
                servers = new ArrayList<>(serverProvider.getServers());
            } catch (IOException e) {
                servers = Collections.emptyList();
                lastFailure = e;
            }
            if (shuffleServers) Collections.shuffle(servers, random);
            for (String server : servers) {
                try {
                    HttpUrl.Builder urlBuilder = HttpUrl.get(server).newBuilder().addPathSegments(path);
                    for (Map.Entry<String, String> item : parameters.entrySet()) {
                        urlBuilder.addQueryParameter(item.getKey(), item.getValue());
                    }
                    Request request = new Request.Builder()
                            .url(urlBuilder.build())
                            .header("User-Agent", USER_AGENT)
                            .header("Accept", "application/json")
                            .get()
                            .build();
                    try (Response response = client.newCall(request).execute()) {
                        ResponseBody body = response.body();
                        String responseText = body == null ? "" : body.string();
                        if (response.isSuccessful() && !responseText.trim().isEmpty()) return responseText;
                        lastFailure = new IOException("Radio Browser mirror returned HTTP " + response.code());
                    }
                } catch (IOException e) {
                    lastFailure = e;
                } catch (RuntimeException e) {
                    lastFailure = new IOException("Radio Browser request could not be built", e);
                }
            }
            if (discoveryAttempt == 0) serverProvider.invalidate();
        }
        if (lastFailure != null) throw lastFailure;
        throw new IOException("No Radio Browser API mirrors are available");
    }

    private static void addIfNotBlank(Map<String, String> parameters, String name, String value) {
        if (value != null && !value.trim().isEmpty()) parameters.put(name, value.trim());
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String normalizeCountryCode(String value) {
        return hasText(value) ? value.trim().toUpperCase(Locale.ROOT) : "";
    }

    private static int clamp(int value, int minimum, int maximum, int fallback) {
        if (value <= 0) return fallback;
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static boolean isApiHost(String host) {
        String value = host == null ? "" : host.toLowerCase(Locale.ROOT).trim();
        while (value.endsWith(".")) value = value.substring(0, value.length() - 1);
        return value.equals(DISCOVERY_HOST) || value.endsWith(".api.radio-browser.info");
    }

    private static String https(String host) {
        return "https://" + host;
    }

    private static final class PlayUrl {
        String url;
    }

    private static final class DnsServerProvider implements ServerProvider {
        private static final long CACHE_MILLIS = TimeUnit.HOURS.toMillis(6);
        private final OkHttpClient client;
        private volatile List<String> cachedServers = Collections.emptyList();
        private volatile long cacheExpiry;

        DnsServerProvider(OkHttpClient client) {
            this.client = client;
        }

        @Override
        public List<String> getServers() throws IOException {
            long now = System.currentTimeMillis();
            List<String> cached = cachedServers;
            if (!cached.isEmpty() && now < cacheExpiry) return new ArrayList<>(cached);
            synchronized (this) {
                if (!cachedServers.isEmpty() && now < cacheExpiry) return new ArrayList<>(cachedServers);
                List<String> discovered = discoverByDns();
                if (discovered.isEmpty()) discovered = discoverFromServerList();
                if (discovered.isEmpty()) discovered.add(https(DISCOVERY_HOST));
                cachedServers = Collections.unmodifiableList(new ArrayList<>(discovered));
                cacheExpiry = now + CACHE_MILLIS;
                return new ArrayList<>(cachedServers);
            }
        }

        @Override
        public synchronized void invalidate() {
            cachedServers = Collections.emptyList();
            cacheExpiry = 0;
        }

        private List<String> discoverByDns() {
            List<String> result = new ArrayList<>();
            try {
                for (InetAddress address : InetAddress.getAllByName(DISCOVERY_HOST)) {
                    String host = address.getCanonicalHostName();
                    if (isApiHost(host)) {
                        String server = https(host.toLowerCase(Locale.ROOT));
                        if (!result.contains(server)) result.add(server);
                    }
                }
            } catch (IOException ignored) {
                // The documented server-list endpoint below is the fallback when DNS discovery fails.
            }
            return result;
        }

        private List<String> discoverFromServerList() {
            List<String> result = new ArrayList<>();
            Request request = new Request.Builder()
                    .url(https(DISCOVERY_HOST) + "/json/servers")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .get()
                    .build();
            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) return result;
                JsonElement root = JsonParser.parseString(response.body().string());
                if (!root.isJsonArray()) return result;
                for (JsonElement item : root.getAsJsonArray()) {
                    if (!item.isJsonObject()) continue;
                    JsonObject object = item.getAsJsonObject();
                    JsonElement name = object.get("name");
                    if (name == null || !name.isJsonPrimitive()) continue;
                    String host = name.getAsString().trim();
                    if (isApiHost(host)) {
                        String server = https(host.toLowerCase(Locale.ROOT));
                        if (!result.contains(server)) result.add(server);
                    }
                }
            } catch (Exception ignored) {
                // Keep discovery best-effort; the all-host entrypoint is used if the list is unavailable.
            }
            return result;
        }
    }
}
