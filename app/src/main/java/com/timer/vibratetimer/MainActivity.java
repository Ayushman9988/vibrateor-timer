package com.timer.vibratetimer;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private EditText etWaitMinutes;
    private EditText etVibrateSeconds;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etWaitMinutes = findViewById(R.id.etWaitMinutes);
        etVibrateSeconds = findViewById(R.id.etVibrateSeconds);
        tvStatus = findViewById(R.id.tvStatus);

        Button btnStart = findViewById(R.id.btnStart);
        Button btnStop = findViewById(R.id.btnStop);
        Button btnTest = findViewById(R.id.btnTest);
        Button btnBattery = findViewById(R.id.btnBattery);

        requestNotificationPermissionIfNeeded();
        updateStatusText();

        btnStart.setOnClickListener(v -> {
            int waitMin = parsePositiveInt(etWaitMinutes.getText().toString(), 5);
            int vibSec = parsePositiveInt(etVibrateSeconds.getText().toString(), 5);

            Intent intent = new Intent(this, VibrateService.class);
            intent.setAction(VibrateService.ACTION_START);
            intent.putExtra(VibrateService.EXTRA_WAIT_MS, waitMin * 60L * 1000L);
            intent.putExtra(VibrateService.EXTRA_VIBRATE_MS, vibSec * 1000L);

            startForegroundService(intent);
            tvStatus.setText("Status: Running (" + waitMin + " min wait -> " + vibSec + "s vibrate)");
            Toast.makeText(this, "Timer started! You can turn off the screen.", Toast.LENGTH_SHORT).show();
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
        if (VibrateService.isRunning) {
            tvStatus.setText("Status: Running in background");
        } else {
            tvStatus.setText("Status: Stopped");
        }
    }

    private int parsePositiveInt(String text, int fallback) {
        try {
            int val = Integer.parseInt(text.trim());
            return val > 0 ? val : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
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
}
