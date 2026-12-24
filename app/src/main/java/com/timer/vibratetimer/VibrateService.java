package com.timer.vibratetimer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

public class VibrateService extends Service {

    public static final String ACTION_START = "ACTION_START";
    public static final String ACTION_STOP = "ACTION_STOP";
    public static final String EXTRA_WAIT_MS = "EXTRA_WAIT_MS";
    public static final String EXTRA_VIBRATE_MS = "EXTRA_VIBRATE_MS";

    private static final String CHANNEL_ID = "vibrate_timer_channel";
    private static final int NOTIFICATION_ID = 1001;

    public static volatile boolean isRunning = false;

    private Thread workerThread;
    private PowerManager.WakeLock wakeLock;
    private Vibrator vibrator;

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vibrator = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopTimer();
            stopSelf();
            return START_NOT_STICKY;
        }

        long waitMs = intent != null ? intent.getLongExtra(EXTRA_WAIT_MS, 5 * 60 * 1000L) : 5 * 60 * 1000L;
        long vibrateMs = intent != null ? intent.getLongExtra(EXTRA_VIBRATE_MS, 5 * 1000L) : 5 * 1000L;

        startForegroundNotification(waitMs, vibrateMs);
        startTimer(waitMs, vibrateMs);

        return START_STICKY;
    }

    private void startForegroundNotification(long waitMs, long vibrateMs) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPendingIntent = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, VibrateService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE
        );

        long mins = waitMs / 60000L;
        long secs = vibrateMs / 1000L;

        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Vibrate Timer Active")
                .setContentText("Every " + mins + " min -> vibrates for " + secs + " sec")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentIntent(openPendingIntent)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        (Icon) null, "STOP", stopPendingIntent
                ).build())
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void startTimer(long waitMs, long vibrateMs) {
        stopTimer();
        isRunning = true;

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VibrateTimer::ScreenOffWakeLock");
            wakeLock.acquire();
        }

        workerThread = new Thread(() -> {
            try {
                while (isRunning && !Thread.currentThread().isInterrupted()) {
                    Thread.sleep(waitMs);
                    if (!isRunning) break;
                    vibrateNow(vibrateMs);
                    Thread.sleep(vibrateMs);
                }
            } catch (InterruptedException ignored) {
                // Stopped cleanly
            }
        });
        workerThread.start();
    }

    private void vibrateNow(long durationMs) {
        if (vibrator == null || !vibrator.hasVibrator()) return;

        VibrationEffect effect = VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE);
        if (Build.VERSION.SDK_INT >= 33) {
            VibrationAttributes attrs = new VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build();
            vibrator.vibrate(effect, attrs);
        } else {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            vibrator.vibrate(effect, attrs);
        }
    }

    private void stopTimer() {
        isRunning = false;
        if (workerThread != null) {
            workerThread.interrupt();
            workerThread = null;
        }
        if (vibrator != null) {
            vibrator.cancel();
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
            wakeLock = null;
        }
    }

    @Override
    public void onDestroy() {
        stopTimer();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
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
}
