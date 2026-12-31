/* Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.amethyst.spoofcontrol;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.app.IGameManagerService;
import android.os.ServiceManager;
import android.os.SystemProperties;
import android.util.Log;
import android.view.View;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.recyclerview.widget.RecyclerView;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.spoof.ISpoofManager;
import com.android.internal.spoof.SpoofProfile;
import com.android.settingslib.widget.SettingsPreferenceGroupAdapter;
import com.android.settingslib.widget.SettingsThemeHelper;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SpoofControlFragment extends PreferenceFragmentCompat {
    private static final String TAG = "SpoofControl";
    static final String PREFS_NAME = "spoof_control_prefs";
    static final String KEY_DISABLE_GAME_DEFAULT_FRAME_RATE = "disable_game_default_frame_rate";
    private static final String PHOTOS_PKG = "com.google.android.apps.photos";
    private static final String PHOTOS_PROFILE = "pixel_xl";
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private SwitchPreferenceCompat mSwitch;
    private SwitchPreferenceCompat mGameProps;
    private SwitchPreferenceCompat mDisableGameDefaultFrameRate;
    private SwitchPreferenceCompat mGoogleFeatures;
    private Preference mOpenPhotos;
    private boolean mResumed;
    private Executor mMainExecutor;
    private boolean mUpdating;
    private boolean mClosing;
    private boolean mFirstRefreshApplied;
    private RecyclerView.ItemAnimator mOriginalItemAnimator;
    private long mRequest;
    private final Runnable mRevealFrame2Runnable = () -> {
        if (!isAdded() || mClosing || getView() == null) return;
        RecyclerView listView = getListView();
        if (listView != null) {
            listView.jumpDrawablesToCurrentState();
            listView.setAlpha(1f);
            if (mOriginalItemAnimator != null) {
                listView.setItemAnimator(mOriginalItemAnimator);
                mOriginalItemAnimator = null;
            }
        }
    };
    private final Runnable mRevealFrame1Runnable = () -> {
        if (!isAdded() || mClosing || getView() == null) return;
        RecyclerView listView = getListView();
        if (listView != null) {
            listView.postOnAnimation(mRevealFrame2Runnable);
        }
    };
    private final Runnable mRevealListRunnable = () -> {
        if (!isAdded() || mClosing || getView() == null) return;
        RecyclerView listView = getListView();
        if (listView != null) {
            listView.removeCallbacks(mRevealFrame1Runnable);
            listView.removeCallbacks(mRevealFrame2Runnable);
            listView.jumpDrawablesToCurrentState();
            listView.setAlpha(1f);
            if (mOriginalItemAnimator != null) {
                listView.setItemAnimator(mOriginalItemAnimator);
                mOriginalItemAnimator = null;
            }
        }
    };
    private static final String GAME_DEFAULT_FRAME_RATE_DISABLED_PROP =
            "debug.graphics.game_default_frame_rate.disabled";
    private final Runnable mGameFrameRatePropertyCallback = () -> {
        Executor executor = mMainExecutor;
        if (executor != null) executor.execute(() -> {
            if (mResumed && isAdded()) refreshGameDefaultFrameRate();
        });
    };

    @Override
    protected RecyclerView.Adapter onCreateAdapter(PreferenceScreen preferenceScreen) {
        if (SettingsThemeHelper.isExpressiveTheme(requireContext())) {
            return new SettingsPreferenceGroupAdapter(preferenceScreen);
        }
        return super.onCreateAdapter(preferenceScreen);
    }

    @Override
    public void onCreatePreferences(Bundle state, String rootKey) {
        setPreferencesFromResource(R.xml.spoof_control_preferences, rootKey);
        mSwitch = findPreference("photos_profile");
        mGameProps = findPreference("game_props");
        mDisableGameDefaultFrameRate = findPreference("disable_game_default_frame_rate");
        mGoogleFeatures = findPreference("google_features");
        mOpenPhotos = findPreference("open_photos");
        mSwitch.setOnPreferenceChangeListener((preference, value) -> {
            if (mUpdating || mClosing) return false;
            updateProfile((Boolean) value);
            return false;
        });
        bindGroup(mGameProps, "game_props");
        bindGroup(mGoogleFeatures, "google_features");
        mDisableGameDefaultFrameRate.setOnPreferenceChangeListener((preference, value) -> {
            if (mClosing) return false;
            boolean disabled = (Boolean) value;
            IGameManagerService gameManager = IGameManagerService.Stub.asInterface(
                    ServiceManager.getService(Context.GAME_SERVICE));
            if (gameManager == null) return false;
            try {
                gameManager.toggleGameDefaultFrameRate(!disabled);
                requireContext().createDeviceProtectedStorageContext()
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_DISABLE_GAME_DEFAULT_FRAME_RATE, disabled)
                        .apply();
                mDisableGameDefaultFrameRate.setChecked(
                        SystemProperties.getBoolean(GAME_DEFAULT_FRAME_RATE_DISABLED_PROP, false));
            } catch (android.os.RemoteException e) {
                Log.e(TAG, "Unable to update game default frame rate", e);
            }
            return false;
        });
        mOpenPhotos.setOnPreferenceClickListener(preference -> {
            try {
                Intent intent = requireContext().getPackageManager()
                        .getLaunchIntentForPackage(PHOTOS_PKG);
                if (intent == null) {
                    showPhotosUnavailable();
                } else {
                    startActivity(intent);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to launch Photos", e);
                showPhotosUnavailable();
            }
            return true;
        });
        refreshPhotosVisibility();
        refreshGameDefaultFrameRate();
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mFirstRefreshApplied = false;
        RecyclerView listView = getListView();
        if (listView != null) {
            mOriginalItemAnimator = listView.getItemAnimator();
            listView.setItemAnimator(null);
            listView.setAlpha(0f);
            listView.postDelayed(mRevealListRunnable, 400L);
        }
    }

    @Override
    public void onDestroyView() {
        if (getView() != null) {
            RecyclerView listView = getListView();
            if (listView != null) {
                listView.removeCallbacks(mRevealListRunnable);
                listView.removeCallbacks(mRevealFrame1Runnable);
                listView.removeCallbacks(mRevealFrame2Runnable);
                listView.setAlpha(1f);
                if (mOriginalItemAnimator != null) {
                    listView.setItemAnimator(mOriginalItemAnimator);
                    mOriginalItemAnimator = null;
                }
            }
        }
        mOriginalItemAnimator = null;
        super.onDestroyView();
    }

    @Override
    public void onResume() {
        super.onResume();
        mResumed = true;
        mMainExecutor = requireContext().getMainExecutor();
        SystemProperties.addChangeCallback(mGameFrameRatePropertyCallback);
        refreshPhotosVisibility();
        refreshGameDefaultFrameRate();
        refresh();
    }

    @Override
    public void onPause() {
        mResumed = false;
        SystemProperties.removeChangeCallback(mGameFrameRatePropertyCallback);
        ++mRequest;
        super.onPause();
    }

    @Override
    public void onDestroy() {
        mClosing = true;
        SystemProperties.removeChangeCallback(mGameFrameRatePropertyCallback);
        ++mRequest;
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    private void refreshGameDefaultFrameRate() {
        if (mDisableGameDefaultFrameRate != null) {
            mDisableGameDefaultFrameRate.setChecked(
                    SystemProperties.getBoolean(GAME_DEFAULT_FRAME_RATE_DISABLED_PROP, false));
        }
    }

    private ISpoofManager manager() {
        return ISpoofManager.Stub.asInterface(ServiceManager.getService("spoof_manager"));
    }

    private void refreshPhotosVisibility() {
        boolean visible = false;
        PackageManager pm = requireContext().getPackageManager();
        try {
            visible = pm.getApplicationInfo(PHOTOS_PKG, 0).enabled
                    && pm.getLaunchIntentForPackage(PHOTOS_PKG) != null;
        } catch (PackageManager.NameNotFoundException | SecurityException ignored) {
            visible = false;
        }
        mOpenPhotos.setVisible(true);
        mOpenPhotos.setSelectable(visible);
        mOpenPhotos.setSummary(visible ? R.string.open_photos_summary
                : R.string.photos_unavailable);
    }

    private void showPhotosUnavailable() {
        mOpenPhotos.setSelectable(false);
        mOpenPhotos.setSummary(R.string.photos_unavailable);
    }

    private void refresh() {
        final long request = ++mRequest;
        if (mFirstRefreshApplied) {
            mSwitch.setEnabled(false);
            mGameProps.setEnabled(false);
            mGoogleFeatures.setEnabled(false);
            mSwitch.setSummary(R.string.loading);
        }
        mExecutor.execute(() -> {
            try {
                List<SpoofProfile> profiles = service().getAdminState();
                boolean game = service().getGroupEnabled("game_props");
                boolean google = service().getGroupEnabled("google_features");
                boolean found = false;
                boolean enabled = false;
                for (SpoofProfile p : profiles) {
                    if (PHOTOS_PKG.equals(p.getPackageName())
                            && PHOTOS_PROFILE.equals(p.getProfileId())) {
                        found = true;
                        enabled = p.isEnabled();
                        break;
                    }
                }
                final boolean profileFound = found;
                final boolean value = enabled;
                post(request, () -> {
                    setGroupChecked(mGameProps, game);
                    setGroupChecked(mGoogleFeatures, google);
                    mGameProps.setEnabled(true);
                    mGoogleFeatures.setEnabled(true);
                    setChecked(value);
                    mSwitch.setSummary(profileFound ? R.string.status_ready : R.string.profile_missing);
                    mSwitch.setEnabled(profileFound);
                    if (!mFirstRefreshApplied) {
                        mFirstRefreshApplied = true;
                        revealListView();
                    }
                });
            } catch (Exception | LinkageError e) {
                fail(request, e);
            }
        });
    }

    private void bindGroup(SwitchPreferenceCompat preference, String group) {
        preference.setOnPreferenceChangeListener((p, value) -> {
            if (mUpdating || mClosing) return false;
            final long request = ++mRequest;
            mGameProps.setEnabled(false);
            mGoogleFeatures.setEnabled(false);
            mExecutor.execute(() -> {
                try {
                    if (!service().setGroupEnabled(group, (Boolean) value))
                        throw new IllegalStateException(getString(R.string.update_failed));
                    boolean game = service().getGroupEnabled("game_props");
                    boolean google = service().getGroupEnabled("google_features");
                    post(request, () -> {
                        setGroupChecked(mGameProps, game);
                        setGroupChecked(mGoogleFeatures, google);
                        mGameProps.setEnabled(true);
                        mGoogleFeatures.setEnabled(true);
                    });
                } catch (Exception | LinkageError e) { failGroup(request, e); }
            });
            return false;
        });
    }

    private void setGroupChecked(SwitchPreferenceCompat preference, boolean checked) {
        mUpdating = true;
        preference.setChecked(checked);
        mUpdating = false;
    }

    private void failGroup(long request, Throwable error) {
        Log.e(TAG, "Spoof group operation failed", error);
        boolean game = mGameProps.isChecked();
        boolean google = mGoogleFeatures.isChecked();
        try {
            ISpoofManager service = service();
            game = service.getGroupEnabled("game_props");
            google = service.getGroupEnabled("google_features");
        } catch (Exception | LinkageError ignored) { }
        final boolean confirmedGame = game;
        final boolean confirmedGoogle = google;
        post(request, () -> {
            setGroupChecked(mGameProps, confirmedGame);
            setGroupChecked(mGoogleFeatures, confirmedGoogle);
            mGameProps.setEnabled(true);
            mGoogleFeatures.setEnabled(true);
        });
    }

    private void updateProfile(boolean enabled) {
        final long request = ++mRequest;
        mSwitch.setEnabled(false);
        mSwitch.setSummary(R.string.loading);
        mExecutor.execute(() -> {
            try {
                if (!service().setProfileEnabled(PHOTOS_PKG, PHOTOS_PROFILE, enabled)) {
                    throw new IllegalStateException(getString(R.string.update_failed));
                }
                List<SpoofProfile> profiles = service().getAdminState();
                boolean found = false;
                boolean actual = false;
                for (SpoofProfile p : profiles) {
                    if (PHOTOS_PKG.equals(p.getPackageName())
                            && PHOTOS_PROFILE.equals(p.getProfileId())) {
                        found = true;
                        actual = p.isEnabled();
                        break;
                    }
                }
                final boolean profileFound = found;
                final boolean value = actual;
                post(request, () -> {
                    setChecked(value);
                    mSwitch.setSummary(profileFound ? R.string.restart_notice : R.string.profile_missing);
                    mSwitch.setEnabled(profileFound);
                });
            } catch (Exception | LinkageError e) {
                fail(request, e);
            }
        });
    }

    private ISpoofManager service() {
        ISpoofManager service = manager();
        if (service == null) {
            throw new IllegalStateException(getString(R.string.service_unavailable));
        }
        return service;
    }

    private void fail(long request, Throwable error) {
        Log.e(TAG, "Spoof profile operation failed", error);
        post(request, () -> {
            setChecked(false);
            mSwitch.setEnabled(false);
            mSwitch.setSummary(getString(R.string.operation_error,
                    error.getMessage() == null ? error.getClass().getSimpleName()
                            : error.getMessage()));
            if (!mFirstRefreshApplied) {
                mFirstRefreshApplied = true;
                revealListView();
            }
        });
    }

    private void revealListView() {
        if (!isAdded() || mClosing || getView() == null) return;
        RecyclerView listView = getListView();
        if (listView != null) {
            listView.removeCallbacks(mRevealListRunnable);
            listView.removeCallbacks(mRevealFrame1Runnable);
            listView.removeCallbacks(mRevealFrame2Runnable);
            listView.postOnAnimation(mRevealFrame1Runnable);
        }
    }

    private void post(long request, Runnable update) {
        if (!isAdded()) return;
        requireActivity().runOnUiThread(() -> {
            if (isAdded() && mResumed && !mClosing && request == mRequest) update.run();
        });
    }

    private void setChecked(boolean checked) {
        mUpdating = true;
        mSwitch.setChecked(checked);
        mUpdating = false;
    }
}
