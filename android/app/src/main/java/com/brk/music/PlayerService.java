package com.brk.music;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.IBinder;
import android.os.PowerManager;

/** Ekran kapalıyken müziği canlı tutar ve bildirim kontrollerini gösterir. */
public class PlayerService extends Service {
    private static PlayerService self;
    private MediaSession session;
    private PowerManager.WakeLock lock;

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("music", "Müzik", NotificationManager.IMPORTANCE_LOW));
        session = new MediaSession(this, "brk");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { MainActivity.run("toggle()"); }
            @Override public void onPause() { MainActivity.run("toggle()"); }
            @Override public void onSkipToNext() { MainActivity.run("step(1)"); }
            @Override public void onSkipToPrevious() { MainActivity.run("step(-1)"); }
        });
        session.setActive(true);
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "brk:music");
        lock.setReferenceCounted(false);
    }

    static void update(String title, String artist, boolean playing) {
        if (self != null) self.show(title, artist, playing);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String action = i == null ? null : i.getAction();
        if (action != null) { MainActivity.run(action); return START_NOT_STICKY; }
        if (i != null) show(i.getStringExtra("title"), i.getStringExtra("artist"), i.getBooleanExtra("playing", false));
        return START_NOT_STICKY;
    }

    private PendingIntent button(String js, int code) {
        return PendingIntent.getService(this, code, new Intent(this, PlayerService.class).setAction(js),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification.Action action(int icon, String name, String js, int code) {
        return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), name, button(js, code)).build();
    }

    private void show(String title, String artist, boolean playing) {
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist).build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
        Notification n = new Notification.Builder(this, "music")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title).setContentText(artist)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setOngoing(playing)
                .addAction(action(android.R.drawable.ic_media_previous, "Önceki", "step(-1)", 1))
                .addAction(action(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, "Çal / durdur", "toggle()", 2))
                .addAction(action(android.R.drawable.ic_media_next, "Sonraki", "step(1)", 3))
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2))
                .build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        if (playing) lock.acquire(6 * 60 * 60 * 1000L); else if (lock.isHeld()) lock.release();
    }

    @Override public void onTaskRemoved(Intent root) { stopSelf(); }

    @Override public void onDestroy() {
        self = null;
        if (lock.isHeld()) lock.release();
        session.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
