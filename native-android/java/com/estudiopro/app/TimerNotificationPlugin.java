package com.estudiopro.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONArray;

@CapacitorPlugin(name = "TimerNotification")
public class TimerNotificationPlugin extends Plugin {
    private static TimerNotificationPlugin instance;

    @Override
    public void load() {
        instance = this;
    }

    @PluginMethod
    public void startTimerNotification(PluginCall call) {
        boolean isRunning = Boolean.TRUE.equals(call.getBoolean("isRunning", true));
        long startTimeMs = call.getLong("startTimeMs", System.currentTimeMillis());
        boolean isFinished = Boolean.TRUE.equals(call.getBoolean("isFinished", false));

        Intent intent = new Intent(getContext(), TimerForegroundService.class);
        intent.setAction(TimerForegroundService.ACTION_SHOW);
        intent.putExtra("isRunning", isRunning);
        intent.putExtra("startTimeMs", startTimeMs);
        intent.putExtra("isFinished", isFinished);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getContext().startForegroundService(intent);
        } else {
            getContext().startService(intent);
        }
        call.resolve();
    }

    @PluginMethod
    public void stopTimerNotification(PluginCall call) {
        Intent intent = new Intent(getContext(), TimerForegroundService.class);
        getContext().stopService(intent);
        SharedPreferences prefs = getContext().getSharedPreferences(TimerForegroundService.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean("isRunning", false).putLong("startTimeMs", 0L).putBoolean("isFinished", false).apply();
        call.resolve();
    }

    @PluginMethod
    public void syncFromNative(PluginCall call) {
        JSObject data = readAndClearPendingState(getContext());
        call.resolve(data);
    }

    public static void emitStateToJS(Context ctx) {
        if (instance != null) {
            JSObject data = readAndClearPendingState(ctx);
            instance.notifyListeners("timerAction", data);
        }
    }

    private static JSObject readAndClearPendingState(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(TimerForegroundService.PREFS_NAME, Context.MODE_PRIVATE);
        JSObject res = new JSObject();
        res.put("isRunning", prefs.getBoolean("isRunning", false));
        res.put("startTimeMs", prefs.getLong("startTimeMs", 0L));
        res.put("isFinished", prefs.getBoolean("isFinished", false));

        String rawLogs = prefs.getString("pendingLogs", "[]");
        try {
            res.put("pendingLogs", new JSArray(rawLogs));
        } catch (Exception e) {
            res.put("pendingLogs", new JSArray());
        }
        prefs.edit().putString("pendingLogs", "[]").apply();
        return res;
    }
}
