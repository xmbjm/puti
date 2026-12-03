package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.RadioFavorite;
import com.fongmi.android.tv.databinding.ActivityRadioBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.radio.RadioBrowserClient;
import com.fongmi.android.tv.radio.RadioCategory;
import com.fongmi.android.tv.radio.RadioFilter;
import com.fongmi.android.tv.radio.RadioRegionDirectory;
import com.fongmi.android.tv.radio.RadioStation;
import com.fongmi.android.tv.radio.RadioStationPage;
import com.fongmi.android.tv.radio.RadioStationPaging;
import com.fongmi.android.tv.service.RadioPlaybackService;
import com.fongmi.android.tv.ui.adapter.RadioStationAdapter;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.UrlUtil;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public class RadioActivity extends BaseActivity implements RadioStationAdapter.Listener, RadioPlaybackService.Callback {
    private static final int CATEGORY_GLOBAL = 0;
    private static final int CATEGORY_CHINA_HOT = 1;
    private static final int CATEGORY_INTERNATIONAL = 2;
    private static final int CATEGORY_CHINA_DIRECTORY = 3;
    private static final int CATEGORY_CHINA_REGION = 4;
    private static final int CATEGORY_CUSTOM = 5;
    private static final int STATION_PAGE_SIZE = 120;

    private ActivityRadioBinding binding;
    private RadioStationAdapter adapter;
    private final RadioBrowserClient client = RadioBrowserClient.get();
    private final AtomicInteger requestGeneration = new AtomicInteger();
    private final Map<String, RadioFavorite> favorites = new LinkedHashMap<>();
    private String countryCode = "";
    private String tag = "";
    private String province = RadioRegionDirectory.SELECTION_REQUIRED;
    private String region = RadioRegionDirectory.SELECTION_REQUIRED;
    private List<RadioCategory> chinaRegions = Collections.emptyList();
    private final Map<String, RadioRegionDirectory.RegionOption> regionOptions = new LinkedHashMap<>();
    private int category = CATEGORY_GLOBAL;
    private boolean filtersReady;
    private boolean regionsReady;
    private boolean updatingRegionOptions;
    private boolean showingFavorites;
    private boolean loadingStationPage;
    private boolean hasMoreStations;
    private int nextStationOffset;
    private StationRequest currentStationRequest;
    private RadioPlaybackService service;
    private RadioStation pendingStation;
    private String miniArtworkKey = "";
    private boolean bound;

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, RadioActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_App);
        super.onCreate(savedInstanceState);
    }

    @NonNull
    @Override
    protected ViewBinding getBinding() {
        return binding = ActivityRadioBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        adapter = new RadioStationAdapter(this);
        binding.recycler.setLayoutManager(new LinearLayoutManager(this));
        binding.recycler.setAdapter(adapter);
        binding.recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                LinearLayoutManager manager = (LinearLayoutManager) recyclerView.getLayoutManager();
                int lastVisible = manager == null ? RecyclerView.NO_POSITION : manager.findLastVisibleItemPosition();
                if (RadioStationPaging.shouldPrefetchMore(lastVisible, adapter.getItemCount(),
                        hasMoreStations, loadingStationPage)) loadNextStationPage();
            }
        });
        binding.empty.setVisibility(View.GONE);
        binding.loading.setVisibility(View.GONE);
        binding.filterRow.setVisibility(View.GONE);
        binding.regionRow.setVisibility(View.GONE);
        binding.countryFilter.setAdapter(createFilterAdapter(Collections.singletonList(
                new RadioFilter("", getString(R.string.radio_country_all)))));
        binding.tagFilter.setAdapter(createFilterAdapter(Collections.singletonList(
                new RadioFilter("", getString(R.string.radio_tag_all)))));
        binding.radioMini.getRoot().setVisibility(View.GONE);
        setupCategories();
        loadFavorites();
        loadCategories();
        loadStations();
    }

    @Override
    protected void initEvent() {
        binding.back.setOnClickListener(view -> finish());
        binding.status.setOnClickListener(view -> loadNextStationPage());
        binding.favorites.setOnClickListener(view -> toggleFavorites());
        binding.searchButton.setOnClickListener(view -> performSearch());
        binding.searchInput.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });
        binding.countryFilter.setOnItemSelectedListener(filterListener(true));
        binding.tagFilter.setOnItemSelectedListener(filterListener(false));
        binding.provinceFilter.setOnItemSelectedListener(provinceListener());
        binding.regionFilter.setOnItemSelectedListener(regionListener());
        binding.radioMini.miniTitle.setOnClickListener(view -> RadioPlayerActivity.start(this));
        binding.radioMini.getRoot().setOnClickListener(view -> RadioPlayerActivity.start(this));
        binding.radioMini.miniPrevious.setOnClickListener(view -> {
            if (service != null) service.previous();
        });
        binding.radioMini.miniNext.setOnClickListener(view -> {
            if (service != null) service.next();
        });
        binding.radioMini.miniPlayPause.setOnClickListener(view -> {
            if (service != null) service.toggle();
        });
    }

    private void setupCategories() {
        addCategory(CATEGORY_GLOBAL, R.string.radio_category_global, true);
        addCategory(CATEGORY_CHINA_HOT, R.string.radio_category_china_hot, false);
        addCategory(CATEGORY_INTERNATIONAL, R.string.radio_category_international, false);
        addCategory(CATEGORY_CHINA_DIRECTORY, R.string.radio_category_china_directory, false);
        addCategory(CATEGORY_CHINA_REGION, R.string.radio_category_china_region, false);
        addCategory(CATEGORY_CUSTOM, R.string.radio_category_custom, false);
    }

    private void addCategory(int value, int label, boolean checked) {
        Chip chip = new Chip(this);
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setCheckable(true);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setChecked(checked);
        chip.setOnClickListener(view -> {
            chip.setChecked(true);
            selectCategory(value);
        });
        binding.categoryGroup.addView(chip);
    }

    private void selectCategory(int selected) {
        if (category == selected && !showingFavorites) {
            loadStations();
            return;
        }
        if (isRegionCategory(selected) && category != selected) {
            province = RadioRegionDirectory.SELECTION_REQUIRED;
            region = RadioRegionDirectory.SELECTION_REQUIRED;
        }
        category = selected;
        showingFavorites = false;
        binding.favorites.setText(R.string.radio_favorites);
        updateFilterVisibility();
        if (isRegionCategory(category)) {
            if (!regionsReady) {
                loadChinaRegions();
            } else {
                updateProvinceOptions();
                updateRegionOptions(true);
            }
        }
        loadStations();
    }

    private void updateFilterVisibility() {
        binding.filterRow.setVisibility(category == CATEGORY_CUSTOM && !showingFavorites ? View.VISIBLE : View.GONE);
        binding.regionRow.setVisibility(isRegionCategory(category) && !showingFavorites ? View.VISIBLE : View.GONE);
    }

    private boolean isRegionCategory(int value) {
        return value == CATEGORY_CHINA_DIRECTORY || value == CATEGORY_CHINA_REGION;
    }

    private AdapterView.OnItemSelectedListener filterListener(boolean country) {
        return new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Object item = parent.getItemAtPosition(position);
                if (!(item instanceof RadioFilter) || !filtersReady || category != CATEGORY_CUSTOM) return;
                String selected = ((RadioFilter) item).getValue();
                if (country ? !selected.equals(countryCode) : !selected.equals(tag)) {
                    if (country) countryCode = selected;
                    else tag = selected;
                    if (!showingFavorites) loadStations();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };
    }

    private AdapterView.OnItemSelectedListener regionListener() {
        return new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Object item = parent.getItemAtPosition(position);
                if (!(item instanceof RadioFilter) || !regionsReady || updatingRegionOptions || !isRegionCategory(category)) return;
                String selected = ((RadioFilter) item).getValue();
                if (!selected.equals(region)) {
                    region = selected;
                    if (!showingFavorites) loadStations();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };
    }

    private AdapterView.OnItemSelectedListener provinceListener() {
        return new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Object item = parent.getItemAtPosition(position);
                if (!(item instanceof RadioFilter) || !regionsReady || !isRegionCategory(category)) return;
                String selected = ((RadioFilter) item).getValue();
                if (!selected.equals(province)) {
                    province = selected;
                    region = RadioRegionDirectory.defaultRegionForProvince(selected, chinaRegions);
                    updateRegionOptions(false);
                    if (!showingFavorites) loadStations();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };
    }

    private ArrayAdapter<RadioFilter> createFilterAdapter(List<RadioFilter> items) {
        ArrayAdapter<RadioFilter> result = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        result.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return result;
    }

    private void loadCategories() {
        Task.execute(() -> {
            List<RadioCategory> countries = Collections.emptyList();
            List<RadioCategory> tags = Collections.emptyList();
            try {
                countries = client.getCountryCodes();
            } catch (Exception ignored) {
            }
            try {
                tags = client.getTags();
            } catch (Exception ignored) {
            }
            List<RadioFilter> countryItems = filters(countries, getString(R.string.radio_country_all));
            List<RadioFilter> tagItems = filters(tags, getString(R.string.radio_tag_all));
            App.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                binding.countryFilter.setAdapter(createFilterAdapter(countryItems));
                binding.tagFilter.setAdapter(createFilterAdapter(tagItems));
                filtersReady = true;
            });
        });
    }

    private void loadChinaRegions() {
        Task.execute(() -> {
            List<RadioCategory> states = Collections.emptyList();
            try {
                states = client.getChinaStates();
            } catch (Exception ignored) {
            }
            List<RadioCategory> result = states;
            App.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                chinaRegions = result;
                regionsReady = true;
                updateProvinceOptions();
                updateRegionOptions(true);
                if (isRegionCategory(category) && !showingFavorites) loadStations();
            });
        });
    }

    private void updateProvinceOptions() {
        List<RadioFilter> items = new ArrayList<>();
        items.add(new RadioFilter(RadioRegionDirectory.SELECTION_REQUIRED, getString(R.string.radio_choose_province)));
        items.add(new RadioFilter(RadioRegionDirectory.ALL,
                getString(R.string.radio_province_all_count, RadioRegionDirectory.totalStationCount(chinaRegions))));
        regionOptions.clear();
        for (RadioRegionDirectory.RegionOption option : RadioRegionDirectory.buildProvinceOptions(chinaRegions)) {
            regionOptions.put(option.key, option);
            items.add(new RadioFilter(option.key, option.label));
        }
        RadioRegionDirectory.RegionOption other = RadioRegionDirectory.buildOtherAggregate(chinaRegions,
                getString(R.string.radio_region_other));
        if (other.stationCount > 0 || !other.stateNames.isEmpty()) {
            regionOptions.put(other.key, other);
            items.add(new RadioFilter(RadioRegionDirectory.OTHER,
                    getString(R.string.radio_region_all_other, other.stationCount)));
        }
        int selection = 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getValue().equals(province)) {
                selection = i;
                break;
            }
        }
        binding.provinceFilter.setAdapter(createFilterAdapter(items));
        binding.provinceFilter.setSelection(selection);
    }

    private void updateRegionOptions(boolean resetSelection) {
        List<RadioFilter> items = new ArrayList<>();
        regionOptions.putAll(regionOptionsFor(chinaRegions));
        items.add(new RadioFilter(RadioRegionDirectory.SELECTION_REQUIRED, getString(R.string.radio_choose_region)));
        if (RadioRegionDirectory.ALL.equals(province)) {
            items.add(new RadioFilter(RadioRegionDirectory.ALL, getString(R.string.radio_region_all)));
            for (RadioRegionDirectory.RegionOption option : RadioRegionDirectory.buildAllRegionOptions(chinaRegions)) {
                regionOptions.put(option.key, option);
                items.add(new RadioFilter(option.key, option.label));
            }
        } else if (RadioRegionDirectory.OTHER.equals(province)) {
            RadioRegionDirectory.RegionOption other = RadioRegionDirectory.buildOtherAggregate(chinaRegions,
                    getString(R.string.radio_region_other));
            if (other.stationCount > 0 || !other.stateNames.isEmpty()) {
                regionOptions.put(other.key, other);
                items.add(new RadioFilter(other.key, getString(R.string.radio_region_all_other, other.stationCount)));
            }
            for (RadioRegionDirectory.RegionOption option : RadioRegionDirectory.buildOtherRegionOptions(chinaRegions)) {
                regionOptions.put(option.key, option);
                items.add(new RadioFilter(option.key, option.label));
            }
        } else {
            RadioRegionDirectory.RegionOption selectedProvince = RadioRegionDirectory.findOption(chinaRegions, province);
            if (selectedProvince != null) {
                regionOptions.put(selectedProvince.key, selectedProvince);
                items.add(new RadioFilter(selectedProvince.key,
                        getString(R.string.radio_region_all_in_province, selectedProvince.label)));
                String provinceKey = province.startsWith("province:") ? province.substring("province:".length()) : "";
                for (RadioRegionDirectory.RegionOption option : RadioRegionDirectory.buildRegionsForProvince(chinaRegions, provinceKey)) {
                    regionOptions.put(option.key, option);
                    items.add(new RadioFilter(option.key, option.label));
                }
            }
        }
        boolean containsCurrent = false;
        for (RadioFilter item : items) containsCurrent |= item.getValue().equals(region);
        if (resetSelection || !containsCurrent) region = RadioRegionDirectory.SELECTION_REQUIRED;
        int selection = 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getValue().equals(region)) {
                selection = i;
                break;
            }
        }
        updatingRegionOptions = true;
        binding.regionFilter.setAdapter(createFilterAdapter(items));
        binding.regionFilter.setSelection(selection);
        updatingRegionOptions = false;
    }

    private Map<String, RadioRegionDirectory.RegionOption> regionOptionsFor(List<RadioCategory> categories) {
        Map<String, RadioRegionDirectory.RegionOption> result = new LinkedHashMap<>();
        for (RadioRegionDirectory.RegionOption option : RadioRegionDirectory.buildAllRegionOptions(categories)) {
            result.put(option.key, option);
        }
        for (RadioRegionDirectory.RegionOption option : RadioRegionDirectory.buildOtherRegionOptions(categories)) {
            result.put(option.key, option);
        }
        for (RadioRegionDirectory.RegionOption option : RadioRegionDirectory.buildProvinceOptions(categories)) {
            result.put(option.key, option);
        }
        result.put(RadioRegionDirectory.TYPE_OTHER,
                RadioRegionDirectory.buildOtherAggregate(categories, getString(R.string.radio_region_other)));
        return result;
    }

    private List<RadioFilter> filters(List<RadioCategory> categories, String allLabel) {
        List<RadioFilter> result = new ArrayList<>();
        result.add(new RadioFilter("", allLabel));
        for (RadioCategory item : categories) {
            if (item != null && item.name != null && !item.name.trim().isEmpty()) {
                result.add(new RadioFilter(item.name.trim(), item.getLabel()));
            }
        }
        return result;
    }

    private void loadFavorites() {
        Task.execute(() -> {
            try {
                List<RadioFavorite> stored = AppDatabase.get().getRadioFavoriteDao().getAll();
                App.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    favorites.clear();
                    for (RadioFavorite favorite : stored) favorites.put(favorite.stationuuid, favorite);
                    adapter.setFavoriteIds(favorites.keySet());
                    if (showingFavorites) renderFavorites();
                });
            } catch (Exception ignored) {
            }
        });
    }

    private void toggleFavorites() {
        showingFavorites = !showingFavorites;
        binding.favorites.setText(showingFavorites ? R.string.radio_all_stations : R.string.radio_favorites);
        updateFilterVisibility();
        if (showingFavorites) renderFavorites();
        else loadStations();
    }

    private void renderFavorites() {
        List<RadioStation> stations = new ArrayList<>();
        for (RadioFavorite favorite : favorites.values()) stations.add(favorite.toStation());
        adapter.setItems(stations);
        binding.loading.setVisibility(View.GONE);
        binding.status.setText(getResources().getQuantityString(R.plurals.radio_station_count, stations.size(), stations.size()));
        showEmpty(stations.isEmpty(), getString(R.string.radio_favorites_empty));
    }

    private void performSearch() {
        showingFavorites = false;
        binding.favorites.setText(R.string.radio_favorites);
        updateFilterVisibility();
        loadStations();
    }

    private void loadStations() {
        final int generation = requestGeneration.incrementAndGet();
        if (isRegionCategory(category) && !regionsReady) {
            currentStationRequest = null;
            loadingStationPage = false;
            hasMoreStations = false;
            nextStationOffset = 0;
            adapter.setItems(Collections.emptyList());
            if (!binding.loading.isShown()) binding.loading.setVisibility(View.VISIBLE);
            binding.empty.setVisibility(View.GONE);
            binding.status.setText(R.string.radio_loading);
            return;
        }
        if (isRegionCategory(category)
                && !RadioRegionDirectory.hasCompleteBrowseSelection(province, region)) {
            currentStationRequest = null;
            loadingStationPage = false;
            hasMoreStations = false;
            nextStationOffset = 0;
            adapter.setItems(Collections.emptyList());
            binding.loading.setVisibility(View.GONE);
            String prompt = RadioRegionDirectory.SELECTION_REQUIRED.equals(province)
                    ? getString(R.string.radio_choose_province_prompt)
                    : getString(R.string.radio_choose_region_prompt);
            binding.status.setText(prompt);
            showEmpty(true, prompt);
            return;
        }
        StationRequest request = new StationRequest(generation, category,
                binding.searchInput.getText().toString().trim(), countryCode, tag, region);
        currentStationRequest = request;
        nextStationOffset = 0;
        hasMoreStations = true;
        loadingStationPage = false;
        adapter.setItems(Collections.emptyList());
        loadStationPage(request, false);
    }

    private void loadNextStationPage() {
        if (showingFavorites || currentStationRequest == null) return;
        loadStationPage(currentStationRequest, true);
    }

    private void loadStationPage(StationRequest request, boolean append) {
        if (request == null || request.generation != requestGeneration.get() || showingFavorites
                || loadingStationPage || (append && !hasMoreStations)) return;
        loadingStationPage = true;
        binding.loading.setVisibility(View.VISIBLE);
        if (!append) {
            binding.empty.setVisibility(View.GONE);
            binding.status.setText(R.string.radio_loading);
        } else {
            binding.status.setText(R.string.radio_loading_more);
        }
        final int offset = append ? nextStationOffset : 0;
        Task.execute(() -> {
            try {
                int pageOffset = offset;
                RadioStationPage page;
                while (true) {
                    page = fetchStationPage(request, pageOffset);
                    if (!page.stations.isEmpty() || !RadioStationPaging.hasNextPage(page, pageOffset)) break;
                    pageOffset = page.nextOffset;
                }
                final RadioStationPage result = page;
                App.post(() -> {
                    if (!isCurrent(request.generation)) return;
                    loadingStationPage = false;
                    binding.loading.setVisibility(View.GONE);
                    nextStationOffset = result.nextOffset;
                    hasMoreStations = RadioStationPaging.hasNextPage(result, offset);
                    int appendedCount;
                    if (append) {
                        appendedCount = adapter.appendItems(result.stations);
                    } else {
                        adapter.setItems(result.stations);
                        appendedCount = adapter.getItemCount();
                    }
                    int count = adapter.getItemCount();
                    String status = getResources().getQuantityString(R.plurals.radio_station_count, count, count);
                    if (hasMoreStations) status += getString(R.string.radio_more_available);
                    binding.status.setText(status);
                    showEmpty(count == 0, getString(R.string.radio_no_stations));
                    LinearLayoutManager manager = (LinearLayoutManager) binding.recycler.getLayoutManager();
                    int lastVisible = manager == null ? RecyclerView.NO_POSITION : manager.findLastVisibleItemPosition();
                    boolean continueAfterDuplicatePage = append
                            && RadioStationPaging.shouldContinueAfterNoNewStations(
                            appendedCount, hasMoreStations, offset, nextStationOffset);
                    if (hasMoreStations && (continueAfterDuplicatePage || RadioStationPaging.shouldPrefetchMore(
                            lastVisible, count, hasMoreStations, loadingStationPage))) {
                        binding.recycler.postDelayed(() -> loadNextStationPage(), 120);
                    }
                });
            } catch (Exception error) {
                App.post(() -> {
                    if (!isCurrent(request.generation)) return;
                    loadingStationPage = false;
                    binding.loading.setVisibility(View.GONE);
                    if (!append) adapter.setItems(Collections.emptyList());
                    binding.status.setText(R.string.radio_api_unavailable);
                    showEmpty(adapter.getItemCount() == 0, getString(R.string.radio_api_unavailable));
                });
            }
        });
    }

    private RadioStationPage fetchStationPage(StationRequest request, int offset) throws Exception {
        switch (request.category) {
            case CATEGORY_CHINA_HOT:
                return request.query.isEmpty()
                        ? client.getChinaPopularPage(STATION_PAGE_SIZE, offset)
                        : client.searchStationsPage(request.query, "CN", "", "", STATION_PAGE_SIZE, offset);
            case CATEGORY_INTERNATIONAL:
                return client.getInternationalPage(request.query, "", STATION_PAGE_SIZE, offset);
            case CATEGORY_CHINA_DIRECTORY:
            case CATEGORY_CHINA_REGION:
                return fetchRegionPage(request, offset);
            case CATEGORY_CUSTOM:
                return client.searchStationsPage(request.query, request.countryCode, "", request.tag, STATION_PAGE_SIZE, offset);
            case CATEGORY_GLOBAL:
            default:
                return request.query.isEmpty()
                        ? client.getGlobalPopularPage(STATION_PAGE_SIZE, offset)
                        : client.searchStationsPage(request.query, "", "", "", STATION_PAGE_SIZE, offset);
        }
    }

    private RadioStationPage fetchRegionPage(StationRequest request, int offset) throws Exception {
        if (RadioRegionDirectory.ALL.equals(request.region)) {
            return client.searchStationsPage(request.query, "CN", "", "", STATION_PAGE_SIZE, offset);
        }
        if (RadioRegionDirectory.TYPE_OTHER.equals(request.region)) {
            RadioStationPage rawPage = client.searchStationsPage(request.query, "CN", "", "", STATION_PAGE_SIZE, offset);
            return RadioStationPaging.filterOtherPage(rawPage, offset);
        }
        RadioRegionDirectory.RegionOption option = RadioRegionDirectory.findOption(chinaRegions, request.region);
        if (option == null || option.stateNames.isEmpty()) {
            return new RadioStationPage(Collections.emptyList(), offset, false);
        }
        return RadioStationPaging.loadRegionPage(option.stateNames, STATION_PAGE_SIZE, offset,
                (state, limit, pageOffset) -> client.searchStationsPage(
                        request.query, "CN", state, "", limit, pageOffset));
    }

    private static final class StationRequest {
        final int generation;
        final int category;
        final String query;
        final String countryCode;
        final String tag;
        final String region;

        StationRequest(int generation, int category, String query, String countryCode, String tag, String region) {
            this.generation = generation;
            this.category = category;
            this.query = query;
            this.countryCode = countryCode;
            this.tag = tag;
            this.region = region;
        }
    }

    private boolean isCurrent(int generation) {
        return generation == requestGeneration.get() && !isFinishing() && !isDestroyed() && !showingFavorites;
    }

    private void showEmpty(boolean empty, String message) {
        binding.empty.setText(message);
        binding.empty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onPlay(RadioStation station) {
        if (station == null) return;
        pendingStation = station;
        if (service == null) {
            RadioPlaybackService.start(this);
            Notify.show(getString(R.string.radio_resolving));
        } else {
            playPending();
        }
    }

    private void playPending() {
        if (service == null || pendingStation == null) return;
        int index = adapter.indexOf(pendingStation);
        service.setQueueAndPlay(new ArrayList<>(adapter.getItems()), index < 0 ? 0 : index);
        pendingStation = null;
    }

    @Override
    public void onFavorite(RadioStation station) {
        if (station == null || station.stationUuid == null || station.stationUuid.trim().isEmpty()) return;
        String uuid = station.stationUuid;
        if (favorites.containsKey(uuid)) {
            favorites.remove(uuid);
            Task.execute(() -> AppDatabase.get().getRadioFavoriteDao().delete(uuid));
        } else {
            RadioFavorite favorite = new RadioFavorite(station);
            favorites.put(uuid, favorite);
            Task.execute(() -> AppDatabase.get().getRadioFavoriteDao().insert(favorite));
        }
        adapter.setFavoriteIds(new LinkedHashSet<>(favorites.keySet()));
        if (showingFavorites) renderFavorites();
    }

    @Override
    public void onRadioStateChanged(RadioPlaybackService current) {
        App.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            RadioStation station = current.current();
            binding.radioMini.getRoot().setVisibility(station == null ? View.GONE : View.VISIBLE);
            renderMiniArtwork(station);
            if (station != null) {
                String subtitle = station.getSubtitle();
                binding.radioMini.miniTitle.setText(subtitle.isEmpty()
                        ? station.getDisplayName()
                        : station.getDisplayName() + " · " + subtitle);
            }
            binding.radioMini.miniPlayPause.setText(current.isPlaying() ? R.string.radio_pause : R.string.radio_play);
        });
    }

    private void renderMiniArtwork(RadioStation station) {
        String favicon = station == null || station.favicon == null ? "" : station.favicon.trim();
        String key = (station == null ? "" : station.stationUuid) + "|" + favicon;
        if (key.equals(miniArtworkKey)) return;
        miniArtworkKey = key;
        binding.radioMini.miniIcon.setContentDescription(station == null
                ? getString(R.string.radio_current_artwork)
                : station.getDisplayName());
        if (favicon.isEmpty()) {
            Glide.with(binding.radioMini.miniIcon).clear(binding.radioMini.miniIcon);
            binding.radioMini.miniIcon.setImageResource(R.drawable.ic_radio_station);
        } else {
            Glide.with(binding.radioMini.miniIcon)
                    .load(UrlUtil.convert(favicon))
                    .placeholder(R.drawable.ic_radio_station)
                    .error(R.drawable.ic_radio_station)
                    .circleCrop()
                    .into(binding.radioMini.miniIcon);
        }
    }

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((RadioPlaybackService.LocalBinder) binder).getService();
            service.addCallback(RadioActivity.this);
            playPending();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            if (service != null) service.removeCallback(RadioActivity.this);
            service = null;
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        bound = bindService(new Intent(this, RadioPlaybackService.class), connection, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        if (bound) {
            if (service != null) service.removeCallback(this);
            unbindService(connection);
            bound = false;
        }
        super.onStop();
    }
}
