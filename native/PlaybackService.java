package com.helldante.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** Foreground service: keeps playback alive with the screen off / app in background and shows media controls. */
public class PlaybackService extends Service {
    public interface Listener { void onAction(String action); }

    public static final String ACT_UPDATE = "hd.update";
    public static final String ACT_PLAY = "hd.play", ACT_PAUSE = "hd.pause", ACT_NEXT = "hd.next", ACT_PREV = "hd.prev", ACT_STOP = "hd.stop";
    private static final String CH = "hd_playback";
    private static final int ID = 4242;

    public static volatile Listener listener;
    public static volatile boolean active = false;

    private PowerManager.WakeLock wl;
    private String title = "HellDante", artist = "";
    private boolean playing = false, fg = false;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? null : i.getAction();
        if (ACT_UPDATE.equals(a)) {
            title = i.getStringExtra("title");
            artist = i.getStringExtra("artist");
            playing = i.getBooleanExtra("playing", false);
            show();
        } else if (ACT_STOP.equals(a)) {
            Listener l = listener; if (l != null) l.onAction("pause");
            shutdown();
        } else if (a != null) {
            Listener l = listener;
            if (l != null) l.onAction(a.substring(3));
        } else if (!fg) {
            show();
        }
        return START_NOT_STICKY;
    }

    private PendingIntent pi(String act, int code) {
        Intent i = new Intent(this, PlaybackService.class).setAction(act);
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void show() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "Playback", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent content = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title == null || title.isEmpty() ? "HellDante" : title)
            .setContentText(artist == null ? "" : artist)
            .setContentIntent(content)
            .setDeleteIntent(pi(ACT_STOP, 5))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .addAction(android.R.drawable.ic_media_previous, "Previous", pi(ACT_PREV, 1))
            .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play", pi(playing ? ACT_PAUSE : ACT_PLAY, 2))
            .addAction(android.R.drawable.ic_media_next, "Next", pi(ACT_NEXT, 3))
            .setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2));
        Notification n = b.build();

        if (playing) {
            active = true;
            if (wl == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HellDante:play");
                wl.setReferenceCounted(false);
            }
            if (!wl.isHeld()) wl.acquire(6 * 60 * 60 * 1000L);
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(ID, n);
            fg = true;
        } else {
            active = false;
            if (wl != null && wl.isHeld()) wl.release();
            if (fg) { stopForeground(false); fg = false; }   // keep notification, make it dismissible
            nm.notify(ID, n);
        }
    }

    private void shutdown() {
        active = false;
        if (wl != null && wl.isHeld()) wl.release();
        stopForeground(true);
        stopSelf();
    }

    @Override public void onTaskRemoved(Intent rootIntent) { shutdown(); }
    @Override public void onDestroy() { active = false; if (wl != null && wl.isHeld()) wl.release(); super.onDestroy(); }
}
