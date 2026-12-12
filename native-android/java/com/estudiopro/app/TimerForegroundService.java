package com.estudiopro.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class TimerForegroundService extends Service {
    public static final String CHANNEL_ID = "estudio-timer-channel";
    public static final int NOTIF_ID = 7001;
    public static final String PREFS_NAME = "ESTUDIO_TIMER_PREFS";

    public static final String ACTION_SHOW = "com.estudiopro.app.ACTION_SHOW";
    public static final String ACTION_START = "com.estudiopro.app.ACTION_START";
    public static final String ACTION_STOP = "com.estudiopro.app.ACTION_STOP";
    public static final String ACTION_RESET = "com.estudiopro.app.ACTION_RESET";
    public static final String ACTION_CLOSE = "com.estudiopro.app.ACTION_CLOSE";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable minuteTick = new Runnable() {
        @Override
        public void run() {
            refreshNotificationNow();
        }
    };

    private final BroadcastReceiver screenAndTickReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshNotificationNow();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_TIME_TICK);
        ContextCompat.registerReceiver(this, screenAndTickReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private void refreshNotificationNow() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("isRunning", false)) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildNotification(prefs));
        }
        scheduleNextMinuteTick(prefs);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_SHOW;
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        if (ACTION_SHOW.equals(action) && intent != null) {
            boolean isRunning = intent.getBooleanExtra("isRunning", true);
            long startTimeMs = intent.getLongExtra("startTimeMs", System.currentTimeMillis());
            boolean isFinished = intent.getBooleanExtra("isFinished", false);
            prefs.edit()
                .putBoolean("isRunning", isRunning)
                .putLong("startTimeMs", startTimeMs)
                .putBoolean("isFinished", isFinished)
                .apply();
        } else if (ACTION_START.equals(action)) {
            boolean isRunning = prefs.getBoolean("isRunning", false);
            if (!isRunning) {
                long now = System.currentTimeMillis();
                prefs.edit()
                    .putBoolean("isRunning", true)
                    .putLong("startTimeMs", now)
                    .putBoolean("isFinished", false)
                    .apply();
                TimerNotificationPlugin.emitStateToJS(this);
            }
        } else if (ACTION_STOP.equals(action)) {
            boolean isRunning = prefs.getBoolean("isRunning", false);
            long startTimeMs = prefs.getLong("startTimeMs", 0L);
            if (isRunning && startTimeMs > 0L) {
                long elapsedSec = Math.max(0L, (System.currentTimeMillis() - startTimeMs) / 1000L);
                appendPendingLog(prefs, elapsedSec);
            }
            prefs.edit()
                .putBoolean("isRunning", false)
                .putLong("startTimeMs", 0L)
                .putBoolean("isFinished", true)
                .apply();
            TimerNotificationPlugin.emitStateToJS(this);
        } else if (ACTION_RESET.equals(action)) {
            prefs.edit()
                .putBoolean("isRunning", false)
                .putLong("startTimeMs", 0L)
                .putBoolean("isFinished", false)
                .apply();
            TimerNotificationPlugin.emitStateToJS(this);
        } else if (ACTION_CLOSE.equals(action)) {
            boolean isFinished = prefs.getBoolean("isFinished", false);
            if (isFinished) {
                handler.removeCallbacks(minuteTick);
                stopForeground(true);
                stopSelf();
                return START_NOT_STICKY;
            }
        }

        Notification notification = buildNotification(prefs);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notification);
        }

        scheduleNextMinuteTick(prefs);
        return START_STICKY;
    }

    private void scheduleNextMinuteTick(SharedPreferences prefs) {
        handler.removeCallbacks(minuteTick);
        if (!prefs.getBoolean("isRunning", false)) return;
        long startTimeMs = prefs.getLong("startTimeMs", 0L);
        if (startTimeMs <= 0L) return;
        long elapsedMs = Math.max(0L, System.currentTimeMillis() - startTimeMs);
        long delayMs = 60000L - (elapsedMs % 60000L);
        if (delayMs < 500L) delayMs = 60000L;
        handler.postDelayed(minuteTick, delayMs);
    }

    private String formatMinutesOrHours(long elapsedMs) {
        long totalMins = Math.max(0L, elapsedMs / 60000L);
        if (totalMins < 60L) {
            return String.format(Locale.US, "%d m", totalMins);
        }
        long hours = totalMins / 60L;
        long mins = totalMins % 60L;
        return String.format(Locale.US, "%d:%02d", hours, mins);
    }

    private void appendPendingLog(SharedPreferences prefs, long seconds) {
        if (seconds <= 0) return;
        try {
            String existing = prefs.getString("pendingLogs", "[]");
            JSONArray arr = new JSONArray(existing);
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            JSONObject obj = new JSONObject();
            obj.put("date", today);
            obj.put("seconds", seconds);
            arr.put(obj);
            prefs.edit().putString("pendingLogs", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private Notification buildNotification(SharedPreferences prefs) {
        boolean isRunning = prefs.getBoolean("isRunning", false);
        long startTimeMs = prefs.getLong("startTimeMs", 0L);
        boolean isFinished = prefs.getBoolean("isFinished", false);

        RemoteViews views = new RemoteViews(getPackageName(), R.layout.notification_timer);

        if (isRunning && startTimeMs > 0L) {
            long elapsed = Math.max(0L, System.currentTimeMillis() - startTimeMs);
            views.setTextViewText(R.id.notif_timer_text, formatMinutesOrHours(elapsed));
        } else {
            views.setTextViewText(R.id.notif_timer_text, "0 m");
        }

        views.setViewVisibility(R.id.btn_notif_close, isFinished ? View.VISIBLE : View.GONE);

        views.setOnClickPendingIntent(R.id.btn_notif_start, actionIntent(ACTION_START, 1));
        views.setOnClickPendingIntent(R.id.btn_notif_stop, actionIntent(ACTION_STOP, 2));
        views.setOnClickPendingIntent(R.id.btn_notif_close, actionIntent(ACTION_CLOSE, 4));

        Intent openAppIntent = new Intent(this, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
            .setOngoing(!isFinished)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .build();
    }

    private PendingIntent actionIntent(String action, int reqCode) {
        Intent i = new Intent(this, TimerForegroundService.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return PendingIntent.getForegroundService(this, reqCode, i, flags);
        }
        return PendingIntent.getService(this, reqCode, i, flags);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                "Cronómetro de Estudio",
                NotificationManager.IMPORTANCE_DEFAULT
            );
            ch.setDescription("Muestra el cronómetro activo en la pantalla de bloqueo");
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(minuteTick);
        try {
            unregisterReceiver(screenAndTickReceiver);
        } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
