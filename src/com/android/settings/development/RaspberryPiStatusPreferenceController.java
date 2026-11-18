/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.util.Log;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

/** Read-only inline status for the Raspberry Pi Developer options category. */
public final class RaspberryPiStatusPreferenceController extends BasePreferenceController {
    private static final String TAG = "RaspberryPiStatus";
    private static final String CPU_POLICY = "/sys/devices/system/cpu/cpufreq/policy0/";
    private static final String CPU_THERMAL = "/sys/devices/virtual/thermal/thermal_zone0/";
    private static final File FAN_HWMON = new File("/sys/devices/platform/cooling_fan/hwmon");
    private static final String CATEGORY = "raspberry_pi_config";

    public RaspberryPiStatusPreferenceController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        if (!"rpi5".equals(Build.DEVICE)) {
            return UNSUPPORTED_ON_DEVICE;
        }
        return CATEGORY.equals(getPreferenceKey()) || readSummary() != null
                ? AVAILABLE_UNSEARCHABLE : CONDITIONALLY_UNAVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        CharSequence summary = readSummary();
        return summary != null ? summary
                : mContext.getText(R.string.raspberry_pi_status_unavailable);
    }

    private CharSequence readSummary() {
        switch (getPreferenceKey()) {
            case "raspberry_pi_fan":
                return readFanSummary();
            case "raspberry_pi_cpu":
                return readCpuSummary();
            case "raspberry_pi_cpu_temperature":
                return readTemperatureSummary();
            case "raspberry_pi_system":
                return mContext.getString(R.string.raspberry_pi_system_summary, Build.MODEL,
                        Build.VERSION.RELEASE_OR_CODENAME,
                        DateUtils.formatElapsedTime(SystemClock.elapsedRealtime() / 1000));
            default:
                return null;
        }
    }

    private CharSequence readCpuSummary() {
        try {
            String governor = readValue(CPU_POLICY + "scaling_governor");
            long frequencyKhz = Long.parseLong(readValue(CPU_POLICY + "scaling_cur_freq"));
            if (frequencyKhz <= 0) {
                Log.w(TAG, "CPU frequency is not positive: " + frequencyKhz);
                return null;
            }
            return mContext.getString(R.string.raspberry_pi_cpu_summary,
                    frequencyKhz / 1000.0, governor);
        } catch (IOException | NumberFormatException | SecurityException e) {
            Log.d(TAG, "CPU frequency or governor unavailable", e);
            return null;
        }
    }

    private static String readValue(String path) throws IOException {
        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
            String value = reader.readLine();
            if (value == null || value.trim().isEmpty()) {
                throw new IOException("Empty sysfs attribute: " + path);
            }
            return value.trim();
        }
    }

    private CharSequence readTemperatureSummary() {
        try {
            if (!"cpu-thermal".equals(readValue(CPU_THERMAL + "type"))) {
                Log.d(TAG, "Thermal zone 0 is not the Raspberry Pi CPU zone");
                return null;
            }
            int milliCelsius = Integer.parseInt(readValue(CPU_THERMAL + "temp"));
            return mContext.getString(R.string.raspberry_pi_cpu_temperature_summary,
                    milliCelsius / 1000.0);
        } catch (IOException | NumberFormatException | SecurityException e) {
            Log.d(TAG, "CPU temperature unavailable", e);
            return null;
        }
    }

    private CharSequence readFanSummary() {
        try {
            File[] monitors = FAN_HWMON.listFiles((dir, name) -> name.matches("hwmon[0-9]+"));
            if (monitors != null) {
                for (File monitor : monitors) {
                    if ("pwmfan".equals(readValue(new File(monitor, "name").getPath()))) {
                        int rpm = Integer.parseInt(
                                readValue(new File(monitor, "fan1_input").getPath()));
                        if (rpm >= 0) {
                            return mContext.getString(R.string.raspberry_pi_fan_summary, rpm);
                        }
                        Log.w(TAG, "Fan speed is negative: " + rpm);
                        return null;
                    }
                }
            }
            Log.d(TAG, "Raspberry Pi fan tachometer not found");
        } catch (IOException | NumberFormatException | SecurityException e) {
            Log.d(TAG, "Fan speed unavailable", e);
        }
        return null;
    }
}
