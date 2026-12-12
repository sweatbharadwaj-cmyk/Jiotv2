package com.jio.jioplay.jiotvplustwo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/** Keeps radio / music alive (foreground, mediaPlayback) when the screen is off or the app is in the background. */
public class ClaudeAudioService extends Service {
    static final String CH = "stv_audio";
    static final int ID = 4712;
    static final String A_PP = "stv.pp", A_NEXT = "stv.next", A_PREV = "stv.prev", A_STOP = "stv.stop";

    private static volatile boolean active;

    public static void stop(Context c) {
        if (!active) return;
        active = false;
        try {
            if (c != null) c.stopService(new Intent(c, ClaudeAudioService.class));
        } catch (Throwable ignore) {}
    }

    public static void stop() {
        if (!active) return;
        active = false;
        try {
            if (ClaudeX.ctx != null) ClaudeX.ctx.stopService(new Intent(ClaudeX.ctx, ClaudeAudioService.class));
        } catch (Throwable ignore) {}
    }

    public static void sync(Context c) {
        try {
            if (c == null) return;
            Intent i = new Intent(c, ClaudeAudioService.class);
            if (ClaudeMode.hasAnyAudioSession()) {
                active = true;
                try {
                    if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
                    else c.startService(i);
                } catch (Throwable t) {
                    try { c.startService(i); } catch (Throwable ignore) {}
                }
            } else if (active) {
                active = false;
                try { c.stopService(i); } catch (Throwable ignore) {}
            }
        } catch (Throwable ignore) {
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    /**
     * Swiped away from Recents: stop everything and end the process, like every other app.
     * (A foreground media service otherwise keeps S.TV+ alive and playing after "Clear all".)
     */
    private void releaseAllForShutdown() {
        active = false;
        try { ClaudeMode.svcStop(); } catch (Throwable ignore) {}
        try { stopForeground(true); } catch (Throwable ignore) {}
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(ID);
        } catch (Throwable ignore) {}
        // owner: on the phone the screen stayed black for minutes after S.TV+ was closed. killProcess() while the video
        // decoder (ExoPlayer/MediaCodec) was still open left the process a zombie the MediaTek phone could not reap
        // ("refused to die"), and every new start of S.TV+ was cancelled -> black screen until a reboot. Release the players
        // first and let Android end the process itself (the service is stopped, so nothing keeps it alive).
        try { ClaudeVideo.stop(); } catch (Throwable ignore) {}
        try { ClaudeMode.stopAudio(); } catch (Throwable ignore) {}
        try { ClaudeCinema.stop(); } catch (Throwable ignore) {}
        try { ClaudeOfflineVideo.stop(); } catch (Throwable ignore) {}
        try { ClaudeOtt.stop(); } catch (Throwable ignore) {}
        try { ClaudeOnlineMusic.stop(); } catch (Throwable ignore) {}
        try { ClaudeYtWeb.releaseBgMusic(); } catch (Throwable ignore) {}
        try { ClaudeYtWeb.bgRelease(); } catch (Throwable ignore) {}
        try { ClaudeYtNative.bgRelease(); } catch (Throwable ignore) {}
        try { ClaudeYt.forceClose(null); } catch (Throwable ignore) {}
        try { ClaudeHome.stopLoops(); } catch (Throwable ignore) {}
        try { ClaudeMode.stopWatchTv(); } catch (Throwable ignore) {}
        try { ClaudeCornerGear.stopLoops(); } catch (Throwable ignore) {}
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        releaseAllForShutdown();
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        releaseAllForShutdown();
        super.onDestroy();
    }

    private PendingIntent act(String a, int rc) {
        Intent i = new Intent(this, ClaudeAudioService.class).setAction(a);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getService(this, rc, i, fl);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        active = true;
        ensureForegroundNotification();
    }

    private void ensureForegroundNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                if (nm != null) {
                    NotificationChannel nc = new NotificationChannel(CH, "S.TV+ Audio", NotificationManager.IMPORTANCE_LOW);
                    nm.createNotificationChannel(nc);
                }
                b = new Notification.Builder(this, CH);
            } else {
                b = new Notification.Builder(this);
            }
            b.setSmallIcon(android.R.drawable.ic_media_play)
             .setContentTitle("S.TV+ Audio")
             .setContentText("Playing")
             .setOngoing(true)
             .setShowWhen(false);
            Notification n = b.build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(ID, n);
            }
        } catch (Throwable t) {
            android.util.Log.e("STVAudio", "ensureForegroundNotification error", t);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        ensureForegroundNotification();
        String a = intent == null ? null : intent.getAction();
        if (A_STOP.equals(a)) {
            active = false;
            ClaudeMode.svcStop();
            try { stopForeground(true); } catch (Throwable ignore) {}
            stopSelf();
            return START_NOT_STICKY;
        }
        if (A_PP.equals(a)) ClaudeMode.svcToggle(this);
        else if (A_NEXT.equals(a)) ClaudeMode.svcStep(this, 1);
        else if (A_PREV.equals(a)) ClaudeMode.svcStep(this, -1);
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                b = new Notification.Builder(this, CH);
            } else {
                b = new Notification.Builder(this);
            }
            boolean paused = ClaudeMode.audioPaused();
            b.setSmallIcon(android.R.drawable.ic_media_play)
                    .setContentTitle(ClaudeMode.audioTitle())
                    .setContentText(ClaudeMode.audioKind() + (ClaudeMode.audioReady() ? (paused ? "  ·  Paused" : "  ·  Playing") : "  ·  Live"))
                    .setOngoing(true)
                    .setShowWhen(false);
            Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (open != null) {
                b.setContentIntent(PendingIntent.getActivity(this, 0, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0)));
            }
            b.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous, "Prev", act(A_PREV, 1)).build());
            b.addAction(new Notification.Action.Builder(paused ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause, paused ? "Play" : "Pause", act(A_PP, 2)).build());
            b.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next, "Next", act(A_NEXT, 3)).build());
            b.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop", act(A_STOP, 4)).build());
            Notification n = b.build();
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(ID, n);
        } catch (Throwable e) {
            android.util.Log.e("STVAudio", "onStartCommand error", e);
        }
        return START_NOT_STICKY;
    }
}
