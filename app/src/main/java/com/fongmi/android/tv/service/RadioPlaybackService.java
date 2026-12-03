package com.fongmi.android.tv.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import androidx.core.app.NotificationCompat;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.radio.RadioBrowserClient;
import com.fongmi.android.tv.radio.RadioQueueNavigation;
import com.fongmi.android.tv.radio.RadioStation;
import com.fongmi.android.tv.ui.activity.RadioPlayerActivity;
import com.fongmi.android.tv.utils.Task;

import java.util.ArrayList;
import java.util.List;

/** Radio-only playback service. It intentionally owns a player and media session separate from music playback. */
public class RadioPlaybackService extends Service {
    public static final String ACTION_PLAY = "com.fongmi.android.tv.radio.PLAY";
    public static final String ACTION_PAUSE = "com.fongmi.android.tv.radio.PAUSE";
    public static final String ACTION_NEXT = "com.fongmi.android.tv.radio.NEXT";
    public static final String ACTION_PREVIOUS = "com.fongmi.android.tv.radio.PREVIOUS";
    public static final String ACTION_STOP = "com.fongmi.android.tv.radio.STOP";
    private static final int NOTIFICATION_ID = 5601;
    private static final String CHANNEL_ID = "radio_playback";

    private final IBinder binder = new LocalBinder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Callback> callbacks = new ArrayList<>();
    private ExoPlayer player;
    private MediaSessionCompat mediaSession;
    private List<RadioStation> queue = new ArrayList<>();
    private int index = -1;
    private int queueVersion;
    private int resolveGeneration;
    private String state = "stopped";
    private boolean foregroundStarted;
    private boolean started;

    public static void start(Context context) {
        Intent intent = new Intent(context, RadioPlaybackService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
        else context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        player = new ExoPlayer.Builder(this).build();
        player.setAudioAttributes(
                new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                true
        );
        player.setHandleAudioBecomingNoisy(true);
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean playing) {
                if (playing) updateState("playing");
                else if (!"resolving".equals(state) && !"stopped".equals(state) && !"error".equals(state)) updateState("paused");
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY && player.isPlaying()) updateState("playing");
                else if (playbackState == Player.STATE_IDLE && "playing".equals(state)) updateState("stopped");
            }

            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException error) {
                updateState("error");
            }
        });

        mediaSession = new MediaSessionCompat(this, "RadioPlaybackSession");
        mediaSession.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                toggle();
            }

            @Override
            public void onPause() {
                pause();
            }

            @Override
            public void onSkipToNext() {
                next();
            }

            @Override
            public void onSkipToPrevious() {
                previous();
            }

            @Override
            public void onStop() {
                stopPlayback();
            }
        });
        mediaSession.setSessionActivity(activityIntent());
        mediaSession.setActive(false);
        createChannel();
        updateMetadata();
        updatePlaybackState();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        started = true;
        ensureForeground();
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PLAY.equals(action)) toggle();
        else if (ACTION_PAUSE.equals(action)) pause();
        else if (ACTION_NEXT.equals(action)) next();
        else if (ACTION_PREVIOUS.equals(action)) previous();
        else if (ACTION_STOP.equals(action)) stopPlayback();
        return START_NOT_STICKY;
    }

    public void setQueueAndPlay(List<RadioStation> stations, int selected) {
        queue = stations == null ? new ArrayList<>() : new ArrayList<>(stations);
        queueVersion++;
        if (queue.isEmpty()) {
            index = -1;
            updateMetadata();
            updateState("stopped");
            return;
        }
        select(selected);
    }

    public void select(int position) {
        if (queue.isEmpty()) return;
        index = RadioQueueNavigation.normalizeIndex(position, queue.size());
        if (index < 0) return;
        final RadioStation station = queue.get(index);
        final int generation = ++resolveGeneration;
        if (player.getPlaybackState() != Player.STATE_IDLE) player.stop();
        ensureForeground();
        updateMetadata();
        updateState("resolving");
        Task.execute(() -> {
            String url = "";
            try {
                url = RadioBrowserClient.get().resolvePlayUrl(station.stationUuid);
            } catch (Exception ignored) {
                // Use the directory's last resolved URL if click tracking/API resolution is unavailable.
            }
            if (url == null || url.trim().isEmpty()) url = station.getPlaybackFallbackUrl();
            final String resolved = url == null ? "" : url.trim();
            main.post(() -> {
                if (generation != resolveGeneration) return;
                if (resolved.isEmpty()) {
                    updateState("error");
                    return;
                }
                MediaItem item = new MediaItem.Builder()
                        .setMediaId(station.stationUuid == null ? "radio" : station.stationUuid)
                        .setUri(resolved)
                        .build();
                player.setMediaItem(item);
                player.prepare();
                player.play();
                updateState("resolving");
            });
        });
    }

    public void next() {
        if (!queue.isEmpty()) select(RadioQueueNavigation.nextIndex(index, queue.size()));
    }

    public void previous() {
        if (!queue.isEmpty()) select(RadioQueueNavigation.previousIndex(index, queue.size()));
    }

    public void toggle() {
        if (player == null || index < 0) return;
        if (player.isPlaying()) {
            pause();
        } else if ("stopped".equals(state) || "error".equals(state) || player.getPlaybackState() == Player.STATE_IDLE) {
            select(index);
        } else {
            player.play();
        }
    }

    public void pause() {
        if (player == null) return;
        if ("resolving".equals(state)) resolveGeneration++;
        player.pause();
        updateState("paused");
    }

    private void stopPlayback() {
        resolveGeneration++;
        if (player != null) player.stop();
        updateState("stopped");
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foregroundStarted = false;
        }
        started = false;
        if (mediaSession != null) mediaSession.setActive(false);
        stopSelf();
    }

    public RadioStation current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    public List<RadioStation> getQueue() {
        return new ArrayList<>(queue);
    }

    public int getIndex() {
        return index;
    }

    public int getQueueVersion() {
        return queueVersion;
    }

    public boolean isPlaying() {
        return player != null && player.isPlaying();
    }

    public String getState() {
        return state;
    }

    public void addCallback(Callback callback) {
        if (callback == null) return;
        if (!callbacks.contains(callback)) callbacks.add(callback);
        callback.onRadioStateChanged(this);
    }

    public void removeCallback(Callback callback) {
        callbacks.remove(callback);
    }

    private void ensureForeground() {
        if (!started) {
            Intent intent = new Intent(this, RadioPlaybackService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
            else startService(intent);
            started = true;
        }
        if (mediaSession != null && !mediaSession.isActive()) mediaSession.setActive(true);
        if (foregroundStarted) return;
        startForeground(NOTIFICATION_ID, notification());
        foregroundStarted = true;
    }

    private void refreshNotification() {
        if (foregroundStarted) {
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) manager.notify(NOTIFICATION_ID, notification());
        }
    }

    private void updateState(String newState) {
        state = newState;
        updatePlaybackState();
        refreshNotification();
        for (Callback callback : new ArrayList<>(callbacks)) callback.onRadioStateChanged(this);
    }

    private void updateMetadata() {
        if (mediaSession == null) return;
        RadioStation station = current();
        if (station == null) {
            mediaSession.setMetadata(null);
            return;
        }
        String subtitle = station.getSubtitle();
        MediaMetadataCompat metadata = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, station.getDisplayName())
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, station.getDisplayName())
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .build();
        mediaSession.setMetadata(metadata);
    }

    private void updatePlaybackState() {
        if (mediaSession == null) return;
        long actions = PlaybackStateCompat.ACTION_PLAY
                | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE
                | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                | PlaybackStateCompat.ACTION_STOP;
        int playback;
        if ("playing".equals(state)) playback = PlaybackStateCompat.STATE_PLAYING;
        else if ("resolving".equals(state)) playback = PlaybackStateCompat.STATE_BUFFERING;
        else if ("error".equals(state)) playback = PlaybackStateCompat.STATE_ERROR;
        else if ("stopped".equals(state)) playback = PlaybackStateCompat.STATE_STOPPED;
        else playback = PlaybackStateCompat.STATE_PAUSED;
        PlaybackStateCompat playbackState = new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(playback, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build();
        mediaSession.setPlaybackState(playbackState);
    }

    private PendingIntent activityIntent() {
        Intent intent = new Intent(this, RadioPlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, 5602, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent action(String action) {
        Intent intent = new Intent(this, RadioPlaybackService.class).setAction(action);
        return PendingIntent.getService(this, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification notification() {
        RadioStation station = current();
        String title = station == null ? getString(R.string.radio_title) : station.getDisplayName();
        String text = station == null ? getString(R.string.radio_stopped) : station.getSubtitle();
        int playIcon = "playing".equals(state) ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(activityIntent())
                .setOngoing(!"stopped".equals(state))
                .setOnlyAlertOnce(true)
                .addAction(android.R.drawable.ic_media_previous, getString(R.string.radio_previous), action(ACTION_PREVIOUS))
                .addAction(playIcon, "playing".equals(state) ? getString(R.string.radio_pause) : getString(R.string.radio_play), action("playing".equals(state) ? ACTION_PAUSE : ACTION_PLAY))
                .addAction(android.R.drawable.ic_media_next, getString(R.string.radio_next), action(ACTION_NEXT))
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2))
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, getString(R.string.radio_title), NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        resolveGeneration++;
        started = false;
        callbacks.clear();
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
        }
        if (player != null) player.release();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    public interface Callback {
        void onRadioStateChanged(RadioPlaybackService service);
    }

    public class LocalBinder extends Binder {
        public RadioPlaybackService getService() {
            return RadioPlaybackService.this;
        }
    }
}
