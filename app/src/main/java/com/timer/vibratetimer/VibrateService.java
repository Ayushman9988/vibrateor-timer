package com.timer.vibratetimer;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

public class VibrateService extends Service {

    public static final String ACTION_START = "com.timer.vibratetimer.ACTION_START";
    public static final String ACTION_STOP = "com.timer.vibratetimer.ACTION_STOP";
    public static final String ACTION_ALARM_TRIGGER = "com.timer.vibratetimer.ACTION_ALARM_TRIGGER";

    public static final String EXTRA_MID_WAIT_MS = "extra_mid_wait_ms";
    public static final String EXTRA_MID_VIBRATE_MS = "extra_mid_vibrate_ms";
    public static final String EXTRA_MAIN_WAIT_MS = "extra_main_wait_ms";
    public static final String EXTRA_MAIN_VIBRATE_MS = "extra_main_vibrate_ms";
    private static final String EXTRA_STEP = "extra_step";

    private static final String STEP_MID = "MID";
    private static final String STEP_MAIN = "MAIN";

    private static final String CHANNEL_ID = "vibrate_timer_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final int ALARM_REQUEST_CODE = 2001;

    private static final String PREFS_NAME = "vibrate_timer_prefs";
    private static final String KEY_RUNNING = "is_running";
    private static final String KEY_MID_WAIT = "mid_wait_ms";
    private static final String KEY_MID_VIB = "mid_vib_ms";
    private static final String KEY_MAIN_WAIT = "main_wait_ms";
    private static final String KEY_MAIN_VIB = "main_vib_ms";

    public static boolean isRunning(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return prefs.getBoolean(KEY_RUNNING, false);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            return START_STICKY;
        }

        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopTimer();
            return START_NOT_STICKY;
        }

        if (ACTION_START.equals(action)) {
            long midWaitMs = intent.getLongExtra(EXTRA_MID_WAIT_MS, 3 * 60_000L);
            long midVibMs = intent.getLongExtra(EXTRA_MID_VIBRATE_MS, 1_000L);
            long mainWaitMs = intent.getLongExtra(EXTRA_MAIN_WAIT_MS, 5 * 60_000L);
            long mainVibMs = intent.getLongExtra(EXTRA_MAIN_VIBRATE_MS, 5_000L);

            saveConfig(true, midWaitMs, midVibMs, mainWaitMs, mainVibMs);
            cancelScheduledAlarm();

            boolean hasMid = midWaitMs > 0 && midVibMs > 0 && midWaitMs < mainWaitMs;
            String summary = buildSummaryText(midWaitMs, midVibMs, mainWaitMs, mainVibMs);
            startForegroundNotification(summary);

            if (hasMid) {
                scheduleNextAlarm(midWaitMs, STEP_MID);
            } else {
                scheduleNextAlarm(mainWaitMs, STEP_MAIN);
            }
            return START_STICKY;
        }

        if (ACTION_ALARM_TRIGGER.equals(action)) {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            if (!prefs.getBoolean(KEY_RUNNING, false)) {
                stopSelf();
                return START_NOT_STICKY;
            }

            long midWaitMs = prefs.getLong(KEY_MID_WAIT, 3 * 60_000L);
            long midVibMs = prefs.getLong(KEY_MID_VIB, 1_000L);
            long mainWaitMs = prefs.getLong(KEY_MAIN_WAIT, 5 * 60_000L);
            long mainVibMs = prefs.getLong(KEY_MAIN_VIB, 5_000L);

            String step = intent.getStringExtra(EXTRA_STEP);
            if (step == null) {
                step = STEP_MAIN;
            }

            // Ensure foreground notification stays active
            startForegroundNotification(buildSummaryText(midWaitMs, midVibMs, mainWaitMs, mainVibMs));

            boolean hasMid = midWaitMs > 0 && midVibMs > 0 && midWaitMs < mainWaitMs;

            if (STEP_MID.equals(step) && hasMid) {
                // Vibrate for mid duration (default 1s at 3 min), then schedule remaining time to main (2 min)
                vibrateWithShortWakeLock(midVibMs);
                long remainingToMain = mainWaitMs - midWaitMs;
                scheduleNextAlarm(remainingToMain, STEP_MAIN);
            } else {
                // Vibrate for main duration (default 5s at 5 min), then start next cycle
                vibrateWithShortWakeLock(mainVibMs);
                if (hasMid) {
                    scheduleNextAlarm(midWaitMs, STEP_MID);
                } else {
                    scheduleNextAlarm(mainWaitMs, STEP_MAIN);
                }
            }
            return START_STICKY;
        }

        return START_STICKY;
    }

    private void saveConfig(boolean running, long midWaitMs, long midVibMs, long mainWaitMs, long mainVibMs) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
                .putBoolean(KEY_RUNNING, running)
                .putLong(KEY_MID_WAIT, midWaitMs)
                .putLong(KEY_MID_VIB, midVibMs)
                .putLong(KEY_MAIN_WAIT, mainWaitMs)
                .putLong(KEY_MAIN_VIB, mainVibMs)
                .apply();
    }

    private String buildSummaryText(long midWaitMs, long midVibMs, long mainWaitMs, long mainVibMs) {
        long midMin = midWaitMs / 60_000L;
        long midSec = midVibMs / 1_000L;
        long mainMin = mainWaitMs / 60_000L;
        long mainSec = mainVibMs / 1_000L;
        if (midWaitMs > 0 && midVibMs > 0 && midWaitMs < mainWaitMs) {
            return midMin + "m -> " + midSec + "s | " + mainMin + "m -> " + mainSec + "s (repeating)";
        }
        return "Every " + mainMin + "m -> " + mainSec + "s vibrate";
    }

    private void scheduleNextAlarm(long delayMs, String nextStep) {
        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }

        Intent triggerIntent = new Intent(this, VibrateService.class);
        triggerIntent.setAction(ACTION_ALARM_TRIGGER);
        triggerIntent.putExtra(EXTRA_STEP, nextStep);

        PendingIntent pendingIntent = PendingIntent.getForegroundService(
                this,
                ALARM_REQUEST_CODE,
                triggerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        long triggerAtMillis = SystemClock.elapsedRealtime() + delayMs;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtMillis, pendingIntent);
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtMillis, pendingIntent);
            }
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtMillis, pendingIntent);
        }
    }

    private void cancelScheduledAlarm() {
        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        Intent triggerIntent = new Intent(this, VibrateService.class);
        triggerIntent.setAction(ACTION_ALARM_TRIGGER);
        PendingIntent pendingIntent = PendingIntent.getForegroundService(
                this,
                ALARM_REQUEST_CODE,
                triggerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        alarmManager.cancel(pendingIntent);
        pendingIntent.cancel();
    }

    private void vibrateWithShortWakeLock(long durationMs) {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock tempLock = null;
        try {
            if (pm != null) {
                tempLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VibrateTimer::PulseWakeLock");
                // Hold wake lock ONLY for the vibration duration + 2 seconds so Android never kills the app
                tempLock.acquire(durationMs + 2000L);
            }
            vibrateNow(durationMs);
        } catch (Exception ignored) {
        }
    }

    private void vibrateNow(long durationMs) {
        Vibrator vibrator;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vibrator = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }

        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }

        VibrationEffect effect = VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes attrs = new VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build();
            vibrator.vibrate(effect, attrs);
        } else {
            AudioAttributes audioAttrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            vibrator.vibrate(effect, audioAttrs);
        }
    }

    private void stopTimer() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_RUNNING, false).apply();
        cancelScheduledAlarm();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Vibrate Timer Service",
                NotificationManager.IMPORTANCE_LOW
        );
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    private void startForegroundNotification(String contentText) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPendingIntent = PendingIntent.getActivity(
                this,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, VibrateService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this,
                1,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Action stopAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                "STOP",
                stopPendingIntent
        ).build();

        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Vibrate Timer Active")
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setOngoing(true)
                .setContentIntent(openPendingIntent)
                .addAction(stopAction)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
