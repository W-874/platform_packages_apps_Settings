/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.bluetooth;

import static android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE;

import android.app.settings.SettingsEnums;
import android.content.Context;
import android.media.AudioDeviceAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.Spatializer;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.overlay.FeatureFactory;
import com.android.settingslib.bluetooth.BluetoothUtils;
import com.android.settingslib.bluetooth.CachedBluetoothDevice;
import com.android.settingslib.core.lifecycle.Lifecycle;
import com.android.settingslib.flags.Flags;
import com.android.settingslib.widget.SegmentedButtonPreference;

/**
 * The controller of the Spatial audio setting in the bluetooth detail settings.
 */
public class BluetoothDetailsSpatialAudioController extends BluetoothDetailsController {
    private static final String KEY_SPATIAL_AUDIO_GROUP = "spatial_audio_group";
    private static final int[] SPATIAL_AUDIO_DEVICE_TYPES = {
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    };
    @VisibleForTesting static final int MODE_OFF = 0;
    @VisibleForTesting static final int MODE_FIXED = 1;
    @VisibleForTesting static final int MODE_TRACKED = 2;

    private final AudioManager mAudioManager;
    private final Spatializer mSpatializer;
    private final Spatializer.OnHeadTrackerAvailableListener mTrackerListener =
            (spatializer, available) -> refresh();
    private final Spatializer.OnSpatializerStateChangedListener mSpatializerListener =
            new Spatializer.OnSpatializerStateChangedListener() {
                @Override
                public void onSpatializerEnabledChanged(Spatializer spatializer, boolean enabled) {
                    refresh();
                }

                @Override
                public void onSpatializerAvailableChanged(Spatializer spatializer,
                        boolean available) {
                    refresh();
                }
            };
    @VisibleForTesting SegmentedButtonPreference mSpatialAudioPreference;
    @VisibleForTesting PreferenceGroup mProfilesContainer;
    private boolean mObserving;
    private boolean mInitialRefresh = true;

    public BluetoothDetailsSpatialAudioController(
            Context context,
            PreferenceFragmentCompat fragment,
            CachedBluetoothDevice device,
            Lifecycle lifecycle) {
        super(context, fragment, device, lifecycle);
        mAudioManager = context.getSystemService(AudioManager.class);
        mSpatializer = FeatureFactory.getFeatureFactory().getBluetoothFeatureProvider()
                .getSpatializer(context);
    }

    @Override
    public boolean isAvailable() {
        return getAvailableDevice() != null;
    }

    @Override
    public void onResume() {
        if (!mObserving && isSpatializerSupported()) {
            mSpatializer.addOnHeadTrackerAvailableListener(
                    mContext.getMainExecutor(), mTrackerListener);
            mSpatializer.addOnSpatializerStateChangedListener(
                    mContext.getMainExecutor(), mSpatializerListener);
            mObserving = true;
        }
        super.onResume();
    }

    @Override
    public void onPause() {
        if (mObserving) {
            mSpatializer.removeOnHeadTrackerAvailableListener(mTrackerListener);
            mSpatializer.removeOnSpatializerStateChangedListener(mSpatializerListener);
            mObserving = false;
        }
        super.onPause();
    }

    @VisibleForTesting
    void selectMode(int mode) {
        final AudioDeviceAttributes device = getAvailableDevice();
        if (device != null) {
            final boolean hasTracker = mSpatializer.hasHeadTracker(device);
            if (mode == MODE_OFF || mode == MODE_FIXED || (mode == MODE_TRACKED && hasTracker)) {
                final boolean enableSpatial = mode != MODE_OFF;
                final boolean enableTracking = mode == MODE_TRACKED;
                final boolean spatialEnabled = isSpatialAudioEnabled(device);
                if (enableSpatial && !spatialEnabled) {
                    mSpatializer.addCompatibleAudioDevice(device);
                }
                if (hasTracker && mSpatializer.isHeadTrackerEnabled(device) != enableTracking) {
                    mSpatializer.setHeadTrackerEnabled(enableTracking, device);
                    mMetricsFeatureProvider.action(mContext, SettingsEnums
                            .ACTION_BLUETOOTH_DEVICE_DETAILS_HEAD_TRACKING_TOGGLE_CLICKED,
                            enableTracking);
                }
                if (!enableSpatial && spatialEnabled) {
                    mSpatializer.removeCompatibleAudioDevice(device);
                }
                if (enableSpatial != spatialEnabled) {
                    mMetricsFeatureProvider.action(mContext, SettingsEnums
                            .ACTION_BLUETOOTH_DEVICE_DETAILS_SPATIAL_AUDIO_TOGGLE_CLICKED,
                            enableSpatial);
                }
            }
        }
        refresh();
    }

    @Override
    public String getPreferenceKey() {
        return KEY_SPATIAL_AUDIO_GROUP;
    }

    @Override
    protected void init(PreferenceScreen screen) {
        mProfilesContainer = screen.findPreference(getPreferenceKey());
        mSpatialAudioPreference = new SegmentedButtonPreference(mProfilesContainer.getContext());
        mSpatialAudioPreference.setKey("spatial_audio");
        mSpatialAudioPreference.setUpButton(MODE_OFF,
                mContext.getString(R.string.spatial_audio_multi_toggle_off),
                R.drawable.ic_spatial_audio_off);
        mSpatialAudioPreference.setUpButton(MODE_FIXED,
                mContext.getString(R.string.spatial_audio_multi_toggle_on),
                R.drawable.ic_spatial_audio);
        mSpatialAudioPreference.setUpButton(MODE_TRACKED,
                mContext.getString(R.string.spatial_audio_multi_toggle_head_tracking_on),
                R.drawable.ic_head_tracking);
        mSpatialAudioPreference.setButtonVisibility(MODE_OFF, true);
        mSpatialAudioPreference.setButtonVisibility(MODE_FIXED, true);
        mSpatialAudioPreference.setOnButtonClickListener((group, id, checked) -> {
            if (checked) {
                selectMode(group.indexOfChild(group.findViewById(id)));
            }
        });
        mProfilesContainer.addPreference(mSpatialAudioPreference);
        refresh();
    }

    @Override
    protected void refresh() {
        if (mProfilesContainer == null) {
            return;
        }
        final AudioDeviceAttributes device = getAvailableDevice();
        mProfilesContainer.setVisible(device != null);
        if (device == null) {
            return;
        }

        final boolean hasTracker = mSpatializer.hasHeadTracker(device);
        final boolean spatialEnabled = isSpatialAudioEnabled(device);
        final boolean trackingEnabled = spatialEnabled && hasTracker
                && mSpatializer.isHeadTrackerEnabled(device);
        mSpatialAudioPreference.setButtonVisibility(MODE_TRACKED, hasTracker);
        mSpatialAudioPreference.setCheckedIndex(!spatialEnabled ? MODE_OFF
                : trackingEnabled ? MODE_TRACKED : MODE_FIXED);

        if (mInitialRefresh) {
            mInitialRefresh = false;
            mMetricsFeatureProvider.action(mContext,
                    SettingsEnums.ACTION_BLUETOOTH_DEVICE_DETAILS_SPATIAL_AUDIO_TRIGGERED,
                    spatialEnabled);
            if (hasTracker) {
                mMetricsFeatureProvider.action(mContext,
                        SettingsEnums.ACTION_BLUETOOTH_DEVICE_DETAILS_HEAD_TRACKING_TRIGGERED,
                        trackingEnabled);
            }
        }
    }

    private boolean isSpatialAudioEnabled(AudioDeviceAttributes device) {
        for (AudioDeviceAttributes enabledDevice : mSpatializer.getCompatibleAudioDevices()) {
            if (device.equalTypeAddress(enabledDevice)) {
                return true;
            }
        }
        return false;
    }

    private boolean isSpatializerSupported() {
        return mSpatializer.getImmersiveAudioLevel() != SPATIALIZER_IMMERSIVE_LEVEL_NONE;
    }

    @Nullable
    private AudioDeviceAttributes getAvailableDevice() {
        if (!isSpatializerSupported()) {
            return null;
        }
        final String address = mCachedDevice.getAddress();
        if (Flags.enableDeterminingSpatialAudioAttributesByProfile()) {
            final AudioDeviceAttributes device = BluetoothUtils.getAudioDeviceAttributesForSpatialAudio(
                    mCachedDevice, mAudioManager.getBluetoothAudioDeviceCategory(address));
            return device != null && mSpatializer.isAvailableForDevice(device) ? device : null;
        }
        for (int type : SPATIAL_AUDIO_DEVICE_TYPES) {
            final AudioDeviceAttributes device = new AudioDeviceAttributes(
                    AudioDeviceAttributes.ROLE_OUTPUT, type, address);
            if (mSpatializer.isAvailableForDevice(device)) {
                return device;
            }
        }
        return null;
    }
}
