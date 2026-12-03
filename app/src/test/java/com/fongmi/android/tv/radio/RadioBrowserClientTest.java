package com.fongmi.android.tv.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;

public class RadioBrowserClientTest {

    private MockWebServer server;

    @Before
    public void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
    }

    @After
    public void tearDown() throws Exception {
        if (server != null) server.close();
    }

    @Test
    public void searchSendsFiltersAndIdentifyingUserAgent() throws Exception {
        server.enqueue(response("[{\"stationuuid\":\"station-1\",\"name\":\"Jazz\",\"countrycode\":\"US\",\"favicon\":\"https://radio.example/logo.png\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioStation> stations = client.searchStations("jazz & blues", "US", "indie rock", 37);

        assertEquals(1, stations.size());
        assertEquals("station-1", stations.get(0).stationUuid);
        assertEquals("https://radio.example/logo.png", stations.get(0).favicon);
        RecordedRequest request = server.takeRequest();
        assertEquals("GET", request.getMethod());
        assertEquals("/json/stations/search", requestUrl(request).encodedPath());
        assertEquals("jazz & blues", requestUrl(request).queryParameter("name"));
        assertEquals("US", requestUrl(request).queryParameter("countrycode"));
        assertEquals("indie rock", requestUrl(request).queryParameter("tag"));
        assertEquals("37", requestUrl(request).queryParameter("limit"));
        assertEquals("clickcount", requestUrl(request).queryParameter("order"));
        assertEquals("true", requestUrl(request).queryParameter("reverse"));
        assertEquals("true", requestUrl(request).queryParameter("hidebroken"));
        assertEquals("WebHTV/5.6.0 (Android)", request.getHeaders().get("User-Agent"));
    }

    @Test
    public void stationPageUsesRawApiOffsetBeforeCountryFiltering() throws Exception {
        server.enqueue(response("[{\"stationuuid\":\"us\",\"countrycode\":\"US\"},{\"stationuuid\":\"cn\",\"countrycode\":\"CN\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        RadioStationPage page = client.searchStationsPage("", "CN", "", "", 2, 7);

        assertEquals(1, page.stations.size());
        assertEquals("cn", page.stations.get(0).stationUuid);
        assertEquals(9, page.nextOffset);
        assertTrue(page.hasMore);
        HttpUrl url = requestUrl(server.takeRequest());
        assertEquals("7", url.queryParameter("offset"));
        assertEquals("2", url.queryParameter("limit"));
    }

    @Test
    public void categoryEndpointsReadOfficialNameAndStationCountFields() throws Exception {
        server.enqueue(response("[{\"name\":\"US\",\"stationcount\":123}]"));
        server.enqueue(response("[{\"name\":\"jazz\",\"stationcount\":45}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioCategory> countries = client.getCountryCodes();
        List<RadioCategory> tags = client.getTags();

        assertEquals("US", countries.get(0).name);
        assertEquals("123", countries.get(0).stationCount);
        assertEquals("jazz", tags.get(0).name);
        assertEquals("45", tags.get(0).stationCount);
        assertEquals("/json/countrycodes", requestUrl(server.takeRequest()).encodedPath());
        assertEquals("/json/tags", requestUrl(server.takeRequest()).encodedPath());
    }

    @Test
    public void categoryDirectoryLoadsFollowingOffsetPage() throws Exception {
        server.enqueue(response(categoryJson(0, 200)));
        server.enqueue(response("[]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioCategory> categories = client.getCountryCodes();

        assertEquals(200, categories.size());
        HttpUrl first = requestUrl(server.takeRequest());
        HttpUrl second = requestUrl(server.takeRequest());
        assertEquals("0", first.queryParameter("offset"));
        assertEquals("200", first.queryParameter("limit"));
        assertEquals("200", second.queryParameter("offset"));
    }

    @Test
    public void playbackRefreshUsesStableStationUuidEndpoint() throws Exception {
        server.enqueue(response("{\"ok\":true,\"stationuuid\":\"123e4567-e89b-12d3-a456-426614174000\",\"url\":\"https://stream.example/live\"}"));
        RadioBrowserClient client = client(server.url("/").toString());

        String url = client.resolvePlayUrl("123e4567-e89b-12d3-a456-426614174000");

        assertEquals("https://stream.example/live", url);
        RecordedRequest request = server.takeRequest();
        assertEquals("/json/url/123e4567-e89b-12d3-a456-426614174000", requestUrl(request).encodedPath());
        assertEquals("WebHTV/5.6.0 (Android)", request.getHeaders().get("User-Agent"));
    }

    @Test
    public void failedMirrorFallsThroughToNextMirror() throws Exception {
        MockWebServer second = new MockWebServer();
        second.start();
        try {
            server.enqueue(new MockResponse.Builder().code(503).body("unavailable").build());
            second.enqueue(response("[]"));
            RadioBrowserClient client = client(
                    server.url("/").toString(),
                    second.url("/").toString());

            List<RadioStation> stations = client.searchStations("", "", "", 10);

            assertTrue(stations.isEmpty());
            assertEquals("/json/stations/search", requestUrl(server.takeRequest()).encodedPath());
            assertEquals("/json/stations/search", requestUrl(second.takeRequest()).encodedPath());
        } finally {
            second.close();
        }
    }

    @Test
    public void allCachedMirrorsFailThenInvalidationDiscoversAWorkingMirrorOnce() throws Exception {
        MockWebServer refreshed = new MockWebServer();
        refreshed.start();
        try {
            server.enqueue(new MockResponse.Builder().code(503).body("unavailable").build());
            refreshed.enqueue(response("[]"));
            boolean[] refreshedMirror = {false};
            int[] invalidations = {0};
            RadioBrowserClient.ServerProvider provider = new RadioBrowserClient.ServerProvider() {
                @Override
                public List<String> getServers() {
                    return Arrays.asList((refreshedMirror[0] ? refreshed : server).url("/").toString());
                }

                @Override
                public void invalidate() {
                    refreshedMirror[0] = true;
                    invalidations[0]++;
                }
            };
            RadioBrowserClient client = new RadioBrowserClient(new OkHttpClient.Builder().build(), provider, false);

            assertTrue(client.searchStations("", "", "", 10).isEmpty());

            assertEquals(1, invalidations[0]);
            assertEquals("/json/stations/search", requestUrl(server.takeRequest()).encodedPath());
            assertEquals("/json/stations/search", requestUrl(refreshed.takeRequest()).encodedPath());
        } finally {
            refreshed.close();
        }
    }

    @Test
    public void stateSearchSendsExactStateAndFiltersNonChinaStations() throws Exception {
        server.enqueue(response("[{\"stationuuid\":\"cn\",\"countrycode\":\"CN\",\"state\":\"Beijing\"},{\"stationuuid\":\"us\",\"countrycode\":\"US\",\"state\":\"Beijing\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioStation> stations = client.searchStations("", " cn ", "Beijing", "", 10);

        assertEquals(1, stations.size());
        assertEquals("cn", stations.get(0).stationUuid);
        HttpUrl url = requestUrl(server.takeRequest());
        assertEquals("CN", url.queryParameter("countrycode"));
        assertEquals("Beijing", url.queryParameter("state"));
        assertEquals("true", url.queryParameter("stateExact"));
    }

    @Test
    public void globalAndChinaPopularDirectoriesUseClickCountOrder() throws Exception {
        server.enqueue(response("[]"));
        server.enqueue(response("[]"));
        RadioBrowserClient client = client(server.url("/").toString());

        client.getGlobalPopularStations(25);
        client.getChinaPopularStations(40);

        HttpUrl global = requestUrl(server.takeRequest());
        HttpUrl china = requestUrl(server.takeRequest());
        assertEquals("/json/stations/search", global.encodedPath());
        assertEquals(null, global.queryParameter("countrycode"));
        assertEquals("clickcount", global.queryParameter("order"));
        assertEquals("25", global.queryParameter("limit"));
        assertEquals("CN", china.queryParameter("countrycode"));
        assertEquals("clickcount", china.queryParameter("order"));
        assertEquals("40", china.queryParameter("limit"));
    }

    @Test
    public void chinaPopularDirectoryDoesNotTrustMirrorCountryFiltering() throws Exception {
        server.enqueue(response("[{\"stationuuid\":\"cn\",\"countrycode\":\"CN\"},{\"stationuuid\":\"us\",\"countrycode\":\"US\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioStation> stations = client.getChinaPopularStations(20);

        assertEquals(1, stations.size());
        assertEquals("cn", stations.get(0).stationUuid);
        assertEquals("CN", requestUrl(server.takeRequest()).queryParameter("countrycode"));
    }

    @Test
    public void internationalPopularExcludesChinaAndUsesOffset() throws Exception {
        server.enqueue(response("[{\"stationuuid\":\"cn\",\"countrycode\":\"CN\"},{\"stationuuid\":\"us\",\"countrycode\":\"US\"}]"));
        server.enqueue(response("[{\"stationuuid\":\"gb\",\"countrycode\":\"GB\"},{\"stationuuid\":\"fr\",\"countrycode\":\"FR\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioStation> stations = client.getInternationalPopularStations(2);

        assertEquals(2, stations.size());
        assertEquals("us", stations.get(0).stationUuid);
        HttpUrl firstPage = requestUrl(server.takeRequest());
        HttpUrl secondPage = requestUrl(server.takeRequest());
        assertEquals("/json/stations/search", firstPage.encodedPath());
        assertEquals("0", firstPage.queryParameter("offset"));
        assertEquals("2", secondPage.queryParameter("offset"));
    }

    @Test
    public void internationalPopularDoesNotTreatUnknownCountryAsForeign() throws Exception {
        server.enqueue(response("[{\"stationuuid\":\"unknown\"},{\"stationuuid\":\"jp\",\"countrycode\":\"JP\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioStation> stations = client.getInternationalPopularStations(1);

        assertEquals(1, stations.size());
        assertEquals("jp", stations.get(0).stationUuid);
    }

    @Test
    public void internationalPopularIgnoresNullStationRecords() throws Exception {
        server.enqueue(response("[null,{\"stationuuid\":\"jp\",\"countrycode\":\"JP\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioStation> stations = client.getInternationalPopularStations(1);

        assertEquals(1, stations.size());
        assertEquals("jp", stations.get(0).stationUuid);
    }

    @Test
    public void internationalSearchPagesAndExcludesChinaAndUnknownCountry() throws Exception {
        server.enqueue(response("[{\"stationuuid\":\"cn\",\"countrycode\":\"CN\"},{\"stationuuid\":\"unknown\"}]"));
        server.enqueue(response("[{\"stationuuid\":\"us\",\"countrycode\":\"US\"},{\"stationuuid\":\"jp\",\"countrycode\":\"JP\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioStation> stations = client.searchInternationalStations("news", "", 2);

        assertEquals(2, stations.size());
        assertEquals("us", stations.get(0).stationUuid);
        assertEquals("jp", stations.get(1).stationUuid);
        HttpUrl firstPage = requestUrl(server.takeRequest());
        HttpUrl secondPage = requestUrl(server.takeRequest());
        assertEquals("news", firstPage.queryParameter("name"));
        assertEquals("0", firstPage.queryParameter("offset"));
        assertEquals("2", secondPage.queryParameter("offset"));
    }

    @Test
    public void chinaStatesAreFilteredByCountryCode() throws Exception {
        server.enqueue(response("[{\"name\":\"Beijing\",\"countrycode\":\"CN\",\"stationcount\":3},{\"name\":\"Texas\",\"countrycode\":\"US\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioCategory> states = client.getChinaStates();

        assertEquals(1, states.size());
        assertEquals("Beijing", states.get(0).name);
        assertEquals("/json/states/China/", requestUrl(server.takeRequest()).encodedPath());
    }

    @Test
    public void chinaStatesWithoutCountryCodeAreKeptBecauseTheEndpointIsCountryScoped() throws Exception {
        server.enqueue(response("[{\"name\":\"Fujian\",\"stationcount\":3}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioCategory> states = client.getChinaStates();

        assertEquals(1, states.size());
        assertEquals("Fujian", states.get(0).name);
    }

    @Test
    public void chinaStatesIgnoreNullCategoryRecords() throws Exception {
        server.enqueue(response("[null,{\"name\":\"Fujian\",\"countrycode\":\"CN\"}]"));
        RadioBrowserClient client = client(server.url("/").toString());

        List<RadioCategory> states = client.getChinaStates();

        assertEquals(1, states.size());
        assertEquals("Fujian", states.get(0).name);
    }

    private static MockResponse response(String body) {
        return new MockResponse.Builder().body(body).build();
    }

    private static String categoryJson(int start, int count) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < count; i++) {
            if (i > 0) json.append(',');
            json.append("{\"name\":\"region-").append(start + i).append("\",\"stationcount\":1}");
        }
        return json.append(']').toString();
    }

    private static HttpUrl requestUrl(RecordedRequest request) {
        return request.getUrl();
    }

    private RadioBrowserClient client(String... servers) {
        List<String> serverList = Arrays.asList(servers);
        return new RadioBrowserClient(
                new OkHttpClient.Builder().build(),
                () -> serverList,
                false);
    }
}
