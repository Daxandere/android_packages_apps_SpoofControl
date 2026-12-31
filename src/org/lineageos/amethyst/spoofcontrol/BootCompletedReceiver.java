/* Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.amethyst.spoofcontrol;

import android.app.IGameManagerService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.ServiceManager;
import android.util.Log;

public class BootCompletedReceiver extends BroadcastReceiver {
    private static final String TAG = "SpoofControlBoot";
    private static final long RETRY_DELAY_MS = 5000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            return;
        }

        Context deContext = context.createDeviceProtectedStorageContext();
        SharedPreferences prefs = deContext.getSharedPreferences(
                SpoofControlFragment.PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(SpoofControlFragment.KEY_DISABLE_GAME_DEFAULT_FRAME_RATE, false)) {
            return;
        }

        if (tryRestoreGameDefaultFrameRate()) {
            return;
        }

        Log.w(TAG, "GameManagerService unavailable on boot; retrying once in 5s");
        final PendingResult pendingResult = goAsync();
        try {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    if (!tryRestoreGameDefaultFrameRate()) {
                        Log.w(TAG, "GameManagerService still unavailable after boot retry");
                    }
                } finally {
                    pendingResult.finish();
                }
            }, RETRY_DELAY_MS);
        } catch (RuntimeException e) {
            pendingResult.finish();
            throw e;
        }
    }

    private static boolean tryRestoreGameDefaultFrameRate() {
        try {
            IGameManagerService gameManager = IGameManagerService.Stub.asInterface(
                    ServiceManager.getService(Context.GAME_SERVICE));
            if (gameManager != null) {
                gameManager.toggleGameDefaultFrameRate(false);
                return true;
            }
            Log.w(TAG, "GameManagerService unavailable on boot");
            return false;
        } catch (Exception e) {
            Log.w(TAG, "Unable to restore game default frame rate on boot", e);
            return false;
        }
    }
}
