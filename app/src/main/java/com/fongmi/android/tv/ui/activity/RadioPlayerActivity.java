package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;

import androidx.annotation.NonNull;
import androidx.viewbinding.ViewBinding;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ActivityRadioPlayerBinding;
import com.fongmi.android.tv.radio.RadioStation;
import com.fongmi.android.tv.service.RadioPlaybackService;
import com.fongmi.android.tv.ui.adapter.RadioStationAdapter;
import com.fongmi.android.tv.utils.UrlUtil;

import java.util.ArrayList;

public class RadioPlayerActivity extends com.fongmi.android.tv.ui.base.BaseActivity implements RadioStationAdapter.Listener, RadioPlaybackService.Callback {
    private ActivityRadioPlayerBinding binding;
    private RadioPlaybackService service;
    private RadioStationAdapter adapter;
    private boolean bound;
    private int renderedQueueVersion = -1;
    private String currentArtworkKey = "";

    public static void start(Activity activity) { activity.startActivity(new Intent(activity, RadioPlayerActivity.class)); }
    @Override protected void onCreate(Bundle savedInstanceState) { setTheme(R.style.Theme_App); super.onCreate(savedInstanceState); }
    @NonNull @Override protected ViewBinding getBinding() { return binding = ActivityRadioPlayerBinding.inflate(getLayoutInflater()); }
    @Override protected void initView(Bundle state) { adapter = new RadioStationAdapter(this); adapter.setFavoriteVisible(false); binding.queue.setLayoutManager(new LinearLayoutManager(this)); binding.queue.setAdapter(adapter); }
    @Override protected void initEvent() { binding.back.setOnClickListener(v -> finish()); binding.previous.setOnClickListener(v -> { if (service != null) service.previous(); }); binding.next.setOnClickListener(v -> { if (service != null) service.next(); }); binding.playPause.setOnClickListener(v -> { if (service != null) service.toggle(); }); }
    @Override protected void onStart() { super.onStart(); bound = bindService(new Intent(this, RadioPlaybackService.class), connection, BIND_AUTO_CREATE); }
    @Override protected void onStop() { if (bound) { if (service != null) service.removeCallback(this); unbindService(connection); bound = false; } super.onStop(); }
    @Override public void onPlay(RadioStation station) { if (service != null) service.select(adapter.indexOf(station)); }
    @Override public void onFavorite(RadioStation station) { }
    @Override public void onRadioStateChanged(RadioPlaybackService current) {
        service = current;
        RadioStation station = current.current();
        binding.current.setText(station == null ? getString(R.string.radio_stopped) : station.getDisplayName());
        binding.subtitle.setText(station == null ? "" : station.getSubtitle());
        binding.state.setText(stateText(current.getState()));
        binding.playPause.setText(current.isPlaying() ? R.string.radio_pause : R.string.radio_play);
        renderArtwork(station);
        if (renderedQueueVersion != current.getQueueVersion()) {
            renderedQueueVersion = current.getQueueVersion();
            adapter.setItems(new ArrayList<>(current.getQueue()));
        }
    }

    private void renderArtwork(RadioStation station) {
        String favicon = station == null || station.favicon == null ? "" : station.favicon.trim();
        String key = (station == null ? "" : station.stationUuid) + "|" + favicon;
        if (key.equals(currentArtworkKey)) return;
        currentArtworkKey = key;
        binding.currentIcon.setContentDescription(station == null
                ? getString(R.string.radio_current_artwork)
                : station.getDisplayName());
        if (favicon.isEmpty()) {
            Glide.with(binding.currentIcon).clear(binding.currentIcon);
            binding.currentIcon.setImageResource(R.drawable.ic_radio_station);
        } else {
            Glide.with(binding.currentIcon)
                    .load(UrlUtil.convert(favicon))
                    .placeholder(R.drawable.ic_radio_station)
                    .error(R.drawable.ic_radio_station)
                    .circleCrop()
                    .into(binding.currentIcon);
        }
    }
    private int stateText(String state) { if ("resolving".equals(state)) return R.string.radio_resolving; if ("error".equals(state)) return R.string.radio_play_failed; if ("playing".equals(state)) return R.string.radio_playing; if ("paused".equals(state)) return R.string.radio_paused; return R.string.radio_stopped; }
    private final ServiceConnection connection = new ServiceConnection() { @Override public void onServiceConnected(ComponentName name, IBinder binder) { service = ((RadioPlaybackService.LocalBinder) binder).getService(); service.addCallback(RadioPlayerActivity.this); } @Override public void onServiceDisconnected(ComponentName name) { if (service != null) service.removeCallback(RadioPlayerActivity.this); service = null; } };
}
