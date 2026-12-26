package com.timer.vibratetimer;

import android.app.Activity;
import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private EditText etMidMinutes;
    private EditText etMidSeconds;
    private EditText etWaitMinutes;
    private EditText etVibrateSeconds;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etMidMinutes = findViewById(R.id.etMidMinutes);
        etMidSeconds = findViewById(R.id.etMidSeconds);
        etWaitMinutes = findViewById(R.id.etWaitMinutes);
        etVibrateSeconds = findViewById(R.id.etVibrateSeconds);
        tvStatus = findViewById(R.id.tvStatus);

        Button btnStart = findViewById(R.id.btnStart);
        Button btnStop = findViewById(R.id.btnStop);
        Button btnTest = findViewById(R.id.btnTest);
        Button btnBattery = findViewById(R.id.btnBattery);

        requestNotificationPermissionIfNeeded();

        btnStart.setOnClickListener(v -> {
            int midMin = parseNonNegativeInt(etMidMinutes.getText().toString().trim(), 3);
            int midSec = parseNonNegativeInt(etMidSeconds.getText().toString().trim(), 1);
            int mainMin = parsePositiveInt(etWaitMinutes.getText().toString().trim(), 5);
            int mainSec = parsePositiveInt(etVibrateSeconds.getText().toString().trim(), 5);

            if (midMin >= mainMin) {
                midMin = 0; // Disable mid alert if it's >= main cycle
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                if (am != null && !am.canScheduleExactAlarms()) {
                    Toast.makeText(this, "Please allow Exact Alarms for non-stop timer.", Toast.LENGTH_LONG).show();
                    Intent exactIntent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    exactIntent.setData(Uri.parse("package:" + getPackageName()));
                    try {
                        startActivity(exactIntent);
                    } catch (Exception ignored) {
                    }
                }
            }

            Intent intent = new Intent(this, VibrateService.class);
            intent.setAction(VibrateService.ACTION_START);
            intent.putExtra(VibrateService.EXTRA_MID_WAIT_MS, midMin * 60_000L);
            intent.putExtra(VibrateService.EXTRA_MID_VIBRATE_MS, midSec * 1_000L);
            intent.putExtra(VibrateService.EXTRA_MAIN_WAIT_MS, mainMin * 60_000L);
            intent.putExtra(VibrateService.EXTRA_MAIN_VIBRATE_MS, mainSec * 1_000L);

            startForegroundService(intent);

            if (midMin > 0 && midSec > 0) {
                tvStatus.setText("Status: Running (" + midMin + "m->" + midSec + "s, " + mainMin + "m->" + mainSec + "s)");
            } else {
                tvStatus.setText("Status: Running (" + mainMin + "m->" + mainSec + "s)");
            }
            Toast.makeText(this, "Timer started! Safe for long screen-off use.", Toast.LENGTH_SHORT).show();
        });

        btnStop.setOnClickListener(v -> {
            Intent intent = new Intent(this, VibrateService.class);
            intent.setAction(VibrateService.ACTION_STOP);
            startService(intent);
            tvStatus.setText("Status: Stopped");
            Toast.makeText(this, "Timer stopped.", Toast.LENGTH_SHORT).show();
        });

        btnTest.setOnClickListener(v -> {
            triggerTestVibration(2000L);
            Toast.makeText(this, "Testing 2s vibration...", Toast.LENGTH_SHORT).show();
        });

        btnBattery.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatusText();
    }

    private void updateStatusText() {
        if (VibrateService.isRunning(this)) {
            tvStatus.setText("Status: Running in background");
        } else {
            tvStatus.setText("Status: Stopped");
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 101);
            }
        }
    }

    private void triggerTestVibration(long durationMs) {
        Vibrator vibrator;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vibrator = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (vibrator != null && vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }

    private int parsePositiveInt(String text, int fallback) {
        try {
            int val = Integer.parseInt(text);
            return val > 0 ? val : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private int parseNonNegativeInt(String text, int fallback) {
        try {
            int val = Integer.parseInt(text);
            return val >= 0 ? val : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }
}
