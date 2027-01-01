package com.johancarrion.tubeweb;

import android.app.*;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.*;
import java.lang.ref.WeakReference;

public final class Playback extends Service {
    static WeakReference<MainActivity> owner = new WeakReference<>(null);
    static Playback active;
    private MediaSession session;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable expire = () -> stopSelf();
    private boolean playing;
    private static final String CHANNEL = "playback";

    private void control(String command) {
        MainActivity activity = owner.get();
        if (activity != null) activity.control(command);
        if ("stop".equals(command) || activity == null) stopSelf();
    }

    @Override public void onCreate() {
        super.onCreate();
        active = this;
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Reproducción", NotificationManager.IMPORTANCE_LOW));
        session = new MediaSession(this, "WebPlayer");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { control("play"); }
            @Override public void onPause() { control("pause"); }
            @Override public void onStop() { control("stop"); }
            @Override public void onSkipToNext() { control("next"); }
            @Override public void onSkipToPrevious() { control("previous"); }
        });
        session.setActive(true);
    }

    private PendingIntent action(String command) {
        return PendingIntent.getService(this, 0, new Intent(this, Playback.class).setAction(command),
                PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && intent.getAction() != null) control(intent.getAction());
        else {
            update(true, intent == null ? "" : intent.getStringExtra("title"));
            if (owner.get() == null) stopSelf();
        }
        return START_NOT_STICKY;
    }

    void update(boolean running, String title) {
        timer.removeCallbacks(expire);
        if (!running) timer.postDelayed(expire, 120000);
        playing = running;
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP |
                PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN, playing ? 1f : 0f).build());
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title)
            .setContentText(getString(R.string.app_name)).setContentIntent(open).setOnlyAlertOnce(true)
            .setOngoing(playing).setDeleteIntent(action("stop"))
            .addAction(android.R.drawable.ic_media_previous, "Anterior", action("previous"))
            .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pausar" : "Reproducir", action(playing ? "pause" : "play"))
            .addAction(android.R.drawable.ic_media_next, "Siguiente", action("next"))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener", action("stop"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                    .setShowActionsInCompactView(0,1,2)).build();
        startForeground(42, n);
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        timer.removeCallbacks(expire);
        session.release();
        active = null;
        super.onDestroy();
    }
}
