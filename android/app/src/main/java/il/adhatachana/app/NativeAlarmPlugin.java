package il.adhatachana.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;

import androidx.core.app.NotificationCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Plays the alarm natively, on the alarm audio stream, so it keeps ringing with the screen off
 * and while the web view is in the background. Also posts a full-screen notification that opens the app.
 */
@CapacitorPlugin(name = "NativeAlarm", permissions = {
        @Permission(strings = { Manifest.permission.POST_NOTIFICATIONS }, alias = "notifications")
})
public class NativeAlarmPlugin extends Plugin {
    private static final String CHANNEL_ID = "alarm_ring";
    private static final int NOTIF_ID = 4711;

    private MediaPlayer player;
    private Vibrator vibrator;
    private AudioManager audio;
    private int previousAlarmVolume = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable ramp;

    @PluginMethod
    public void start(PluginCall call) {
        stopInternal();
        Context ctx = getContext();
        String sound = call.getString("sound", "chimes");
        Float vol = call.getFloat("volume", 1f);
        float volume = vol == null ? 1f : Math.max(0.1f, Math.min(1f, vol));
        boolean gradual = call.getBoolean("gradual", true);
        boolean vibrate = call.getBoolean("vibrate", true);
        String data = call.getString("data");
        String title = call.getString("title", "מתקרבים ליעד");
        String text = call.getString("text", "");

        try {
            audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            try {
                int max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                previousAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM);
                audio.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, Math.round(max * volume)), 0);
            } catch (Exception ignored) {
                previousAlarmVolume = -1;
            }

            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            File custom = new File(ctx.getFilesDir(), "custom_alarm.bin");
            if ("custom".equals(sound) && custom.exists() && custom.length() > 0) {
                player.setDataSource(custom.getAbsolutePath());
            } else if (data != null && data.length() > 0) {
                File f = new File(ctx.getCacheDir(), "custom_alarm.bin");
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(Base64.decode(data, Base64.DEFAULT));
                }
                player.setDataSource(f.getAbsolutePath());
            } else {
                int id = ctx.getResources().getIdentifier("snd_" + sound, "raw", ctx.getPackageName());
                if (id == 0) id = ctx.getResources().getIdentifier("snd_chimes", "raw", ctx.getPackageName());
                AssetFileDescriptor afd = ctx.getResources().openRawResourceFd(id);
                player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                afd.close();
            }
            player.setLooping(true);
            player.prepare();
            final float[] level = { gradual ? 0.2f : 1f };
            player.setVolume(level[0], level[0]);
            player.start();
            if (gradual) {
                ramp = new Runnable() {
                    @Override
                    public void run() {
                        if (player == null) return;
                        level[0] = Math.min(1f, level[0] + 0.1f);
                        try { player.setVolume(level[0], level[0]); } catch (Exception ignored) { }
                        if (level[0] < 1f) handler.postDelayed(this, 1500);
                    }
                };
                handler.postDelayed(ramp, 1500);
            }
        } catch (Exception e) {
            stopInternal();
            call.reject("alarm_failed: " + e.getMessage());
            return;
        }

        if (vibrate) {
            try {
                vibrator = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
                long[] pattern = { 0, 400, 150, 400, 150, 800, 1000 };
                if (vibrator != null) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0));
                    } else {
                        vibrator.vibrate(pattern, 0);
                    }
                }
            } catch (Exception ignored) { }
        }

        try { showNotification(ctx, title, text); } catch (Exception ignored) { }
        call.resolve();
    }

    @PluginMethod
    public void customChunk(PluginCall call) {
        try {
            String data = call.getString("data", "");
            boolean reset = call.getBoolean("reset", false);
            File f = new File(getContext().getFilesDir(), "custom_alarm.bin");
            try (FileOutputStream out = new FileOutputStream(f, !reset)) {
                out.write(Base64.decode(data, Base64.DEFAULT));
            }
            call.resolve();
        } catch (Exception e) {
            call.reject("custom_failed");
        }
    }

    @PluginMethod
    public void stop(PluginCall call) {
        stopInternal();
        call.resolve();
    }

    @PluginMethod
    public void checkNotifications(PluginCall call) {
        JSObject r = new JSObject();
        boolean ok = Build.VERSION.SDK_INT < 33 || getPermissionState("notifications") == PermissionState.GRANTED;
        r.put("display", ok ? "granted" : "prompt");
        call.resolve(r);
    }

    @PluginMethod
    public void requestNotifications(PluginCall call) {
        if (Build.VERSION.SDK_INT < 33 || getPermissionState("notifications") == PermissionState.GRANTED) {
            JSObject r = new JSObject();
            r.put("display", "granted");
            call.resolve(r);
            return;
        }
        requestPermissionForAlias("notifications", call, "notificationsCallback");
    }

    @PermissionCallback
    private void notificationsCallback(PluginCall call) {
        JSObject r = new JSObject();
        r.put("display", getPermissionState("notifications") == PermissionState.GRANTED ? "granted" : "denied");
        call.resolve(r);
    }

    @PluginMethod
    public void openBattery(PluginCall call) {
        Context ctx = getContext();
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            Intent i;
            if (pm != null && !pm.isIgnoringBatteryOptimizations(ctx.getPackageName())) {
                i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.getPackageName()));
            } else {
                i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject("battery_settings_failed");
        }
    }

    @PluginMethod
    public void isIgnoringBattery(PluginCall call) {
        JSObject r = new JSObject();
        try {
            PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
            r.put("value", pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName()));
        } catch (Exception e) {
            r.put("value", false);
        }
        call.resolve(r);
    }

    private void showNotification(Context ctx, String title, String text) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "אזעקת הגעה", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setBypassDnd(true);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true)
                .build();
        nm.notify(NOTIF_ID, n);
    }

    private void stopInternal() {
        if (ramp != null) { handler.removeCallbacks(ramp); ramp = null; }
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        if (vibrator != null) {
            try { vibrator.cancel(); } catch (Exception ignored) { }
            vibrator = null;
        }
        if (audio != null && previousAlarmVolume >= 0) {
            try { audio.setStreamVolume(AudioManager.STREAM_ALARM, previousAlarmVolume, 0); } catch (Exception ignored) { }
            previousAlarmVolume = -1;
        }
        try {
            NotificationManager nm = (NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Exception ignored) { }
    }

    @Override
    protected void handleOnDestroy() {
        stopInternal();
        super.handleOnDestroy();
    }
}
