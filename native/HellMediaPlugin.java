package com.helldante.app;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Size;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

@CapacitorPlugin(
    name = "HellMedia",
    permissions = {
        @Permission(alias = "audio", strings = { Manifest.permission.READ_MEDIA_AUDIO }),
        @Permission(alias = "storage", strings = { Manifest.permission.READ_EXTERNAL_STORAGE }),
        @Permission(alias = "notif", strings = { Manifest.permission.POST_NOTIFICATIONS })
    }
)
public class HellMediaPlugin extends Plugin {

    private String mediaAlias() {
        return Build.VERSION.SDK_INT >= 33 ? "audio" : "storage";
    }

    @Override
    public void load() {
        PlaybackService.listener = action -> {
            JSObject o = new JSObject();
            o.put("action", action);
            notifyListeners("action", o);
        };
    }

    @PluginMethod
    public void access(PluginCall call) {
        boolean request = call.getBoolean("request", true);
        boolean granted = getPermissionState(mediaAlias()) == PermissionState.GRANTED;
        if (granted) {
            JSObject r = new JSObject();
            r.put("granted", true);
            call.resolve(r);
        } else if (request) {
            String[] aliases = Build.VERSION.SDK_INT >= 33 ? new String[] { "audio", "notif" } : new String[] { "storage" };
            requestPermissionForAliases(aliases, call, "accessCallback");
        } else {
            JSObject r = new JSObject();
            r.put("granted", false);
            call.resolve(r);
        }
    }

    @PermissionCallback
    private void accessCallback(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", getPermissionState(mediaAlias()) == PermissionState.GRANTED);
        call.resolve(r);
    }

    @PluginMethod
    public void scan(PluginCall call) {
        final int minMs = call.getInt("minSeconds", 30) * 1000;
        getBridge().execute(() -> {
            try {
                Uri uri = Build.VERSION.SDK_INT >= 29
                    ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                    : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                String[] proj = {
                    MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DATE_ADDED
                };
                String sel = MediaStore.Audio.Media.DURATION + ">=? AND "
                    + MediaStore.Audio.Media.IS_NOTIFICATION + "=0 AND "
                    + MediaStore.Audio.Media.IS_RINGTONE + "=0 AND "
                    + MediaStore.Audio.Media.IS_ALARM + "=0";
                ContentResolver cr = getContext().getContentResolver();
                JSArray out = new JSArray();
                try (Cursor c = cr.query(uri, proj, sel, new String[] { String.valueOf(minMs) },
                        MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
                    while (c != null && c.moveToNext()) {
                        long id = c.getLong(0);
                        String path = c.getString(6);
                        JSObject o = new JSObject();
                        o.put("id", id);
                        o.put("uri", ContentUris.withAppendedId(uri, id).toString());
                        o.put("title", clean(c.getString(1), "Unknown title"));
                        o.put("artist", clean(c.getString(2), "Unknown artist"));
                        o.put("album", clean(c.getString(3), "Unknown album"));
                        o.put("albumId", c.getLong(4));
                        o.put("dur", c.getLong(5));
                        o.put("path", path == null ? "" : path);
                        o.put("added", c.getLong(7));
                        o.put("genre", "Unknown genre");
                        o.put("folder", folderOf(path));
                        out.put(o);
                    }
                }
                if (Build.VERSION.SDK_INT >= 30) applyGenres(cr, out);
                JSObject r = new JSObject();
                r.put("tracks", out);
                call.resolve(r);
            } catch (Exception e) {
                call.reject("scan failed: " + e.getMessage());
            }
        });
    }

    private void applyGenres(ContentResolver cr, JSArray out) {
        try {
            java.util.HashMap<Long, String> g = new java.util.HashMap<>();
            Uri gu = MediaStore.Audio.Genres.getContentUri(MediaStore.VOLUME_EXTERNAL);
            try (Cursor gc = cr.query(gu, new String[] { MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME }, null, null, null)) {
                while (gc != null && gc.moveToNext()) {
                    long gid = gc.getLong(0);
                    String name = gc.getString(1);
                    if (name == null || name.trim().isEmpty()) continue;
                    Uri mu = MediaStore.Audio.Genres.Members.getContentUri(MediaStore.VOLUME_EXTERNAL, gid);
                    try (Cursor mc = cr.query(mu, new String[] { MediaStore.Audio.Media._ID }, null, null, null)) {
                        while (mc != null && mc.moveToNext()) g.put(mc.getLong(0), name.trim());
                    }
                }
            }
            for (int i = 0; i < out.length(); i++) {
                JSObject o = (JSObject) out.get(i);
                String name = g.get(o.getLong("id"));
                if (name != null) o.put("genre", name);
            }
        } catch (Exception ignored) { }
    }

    private static String clean(String s, String fallback) {
        if (s == null) return fallback;
        s = s.trim();
        return (s.isEmpty() || s.equals("<unknown>")) ? fallback : s;
    }

    private static String folderOf(String path) {
        if (path == null || path.isEmpty()) return "Storage";
        String p = path.replaceFirst("^/storage/emulated/\\d+/", "").replaceFirst("^/storage/[^/]+/", "");
        int i = p.lastIndexOf('/');
        return i > 0 ? p.substring(0, i) : "Storage";
    }

    @PluginMethod
    public void art(PluginCall call) {
        final String uriStr = call.getString("uri", "");
        final long albumId = call.getLong("albumId", 0L);
        getBridge().execute(() -> {
            JSObject r = new JSObject();
            Bitmap bmp = null;
            try {
                ContentResolver cr = getContext().getContentResolver();
                if (Build.VERSION.SDK_INT >= 29) {
                    bmp = cr.loadThumbnail(Uri.parse(uriStr), new Size(320, 320), null);
                } else if (albumId > 0) {
                    Uri au = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId);
                    try (InputStream in = cr.openInputStream(au)) {
                        if (in != null) bmp = BitmapFactory.decodeStream(in);
                    }
                }
            } catch (Exception ignored) { }
            if (bmp != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, bos);
                r.put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP));
            }
            call.resolve(r);
        });
    }

    @PluginMethod
    public void nowPlaying(PluginCall call) {
        Context ctx = getContext();
        Intent i = new Intent(ctx, PlaybackService.class);
        i.setAction(PlaybackService.ACT_UPDATE);
        i.putExtra("title", call.getString("title", ""));
        i.putExtra("artist", call.getString("artist", ""));
        i.putExtra("album", call.getString("album", ""));
        i.putExtra("playing", call.getBoolean("playing", false));
        try {
            if (call.getBoolean("playing", false) && Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i); else ctx.startService(i);
        } catch (Exception ignored) { }
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        getContext().stopService(new Intent(getContext(), PlaybackService.class));
        call.resolve();
    }
}
