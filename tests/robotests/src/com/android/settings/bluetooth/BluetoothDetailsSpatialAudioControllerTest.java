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

import static android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_MULTICHANNEL;
import static android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE;

import static com.android.settings.bluetooth.BluetoothDetailsSpatialAudioController.MODE_FIXED;
import static com.android.settings.bluetooth.BluetoothDetailsSpatialAudioController.MODE_OFF;
import static com.android.settings.bluetooth.BluetoothDetailsSpatialAudioController.MODE_TRACKED;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.settings.SettingsEnums;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.media.AudioDeviceAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.Spatializer;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.preference.PreferenceCategory;

import com.android.settings.testutils.FakeFeatureFactory;
import com.android.settingslib.bluetooth.A2dpProfile;
import com.android.settingslib.bluetooth.LeAudioProfile;
import com.android.settingslib.core.lifecycle.Lifecycle;
import com.android.settingslib.flags.Flags;
import com.android.settingslib.widget.SegmentedButtonPreference;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
public class BluetoothDetailsSpatialAudioControllerTest extends BluetoothDetailsControllerTestBase {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    private static final String MAC_ADDRESS = "04:52:C7:0B:D8:3C";

    @Mock private AudioManager mAudioManager;
    @Mock private Spatializer mSpatializer;
    @Mock private Lifecycle mSpatialAudioLifecycle;
    @Mock private PreferenceCategory mProfilesContainer;
    @Mock private SegmentedButtonPreference mSpatialAudioPref;
    @Mock private BluetoothDevice mBluetoothDevice;
    @Mock private A2dpProfile mA2dpProfile;
    @Mock private LeAudioProfile mLeAudioProfile;

    private AudioDeviceAttributes mAvailableDevice;

    private BluetoothDetailsSpatialAudioController mController;
    private FakeFeatureFactory mFeatureFactory;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mContext = spy(RuntimeEnvironment.application);
        mFeatureFactory = FakeFeatureFactory.setupForTest();

        when(mContext.getSystemService(AudioManager.class)).thenReturn(mAudioManager);
        when(mAudioManager.getSpatializer()).thenReturn(mSpatializer);
        when(mCachedDevice.getAddress()).thenReturn(MAC_ADDRESS);
        when(mCachedDevice.getDevice()).thenReturn(mBluetoothDevice);
        when(mCachedDevice.getProfiles()).thenReturn(List.of(mA2dpProfile, mLeAudioProfile));
        when(mA2dpProfile.isEnabled(mBluetoothDevice)).thenReturn(true);
        when(mA2dpProfile.getProfileId()).thenReturn(BluetoothProfile.A2DP);
        when(mLeAudioProfile.getProfileId()).thenReturn(BluetoothProfile.LE_AUDIO);
        when(mFeatureFactory.getBluetoothFeatureProvider().getSpatializer(mContext))
                .thenReturn(mSpatializer);

        mController =
                new BluetoothDetailsSpatialAudioController(
                        mContext, mFragment, mCachedDevice, mSpatialAudioLifecycle);
        mController.mProfilesContainer = mProfilesContainer;
        mController.mSpatialAudioPreference = mSpatialAudioPref;

        when(mSpatializer.getImmersiveAudioLevel())
                .thenReturn(SPATIALIZER_IMMERSIVE_LEVEL_MULTICHANNEL);
        mAvailableDevice =
                new AudioDeviceAttributes(
                        AudioDeviceAttributes.ROLE_OUTPUT,
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                        MAC_ADDRESS);
        when(mSpatializer.isAvailableForDevice(mAvailableDevice)).thenReturn(true);
    }

    @Test
    public void isAvailable_forSpatializerWithLevelNone_returnsFalse() {
        when(mSpatializer.getImmersiveAudioLevel()).thenReturn(SPATIALIZER_IMMERSIVE_LEVEL_NONE);
        assertThat(mController.isAvailable()).isFalse();
    }

    @Test
    public void isAvailable_forSpatializerWithLevelNotNone_returnsTrue() {
        when(mSpatializer.getImmersiveAudioLevel())
                .thenReturn(SPATIALIZER_IMMERSIVE_LEVEL_MULTICHANNEL);
        assertThat(mController.isAvailable()).isTrue();
    }

    @Test
    public void refresh_unavailableForThisDevice_hidesSpatialAudioGroup() {
        when(mSpatializer.isAvailableForDevice(mAvailableDevice)).thenReturn(false);

        mController.refresh();

        verify(mProfilesContainer).setVisible(false);
    }

    @Test
    public void refresh_offWithTracker_showsTrackedOptionAndSelectsOff() {
        when(mSpatializer.hasHeadTracker(mAvailableDevice)).thenReturn(true);

        mController.refresh();

        verify(mProfilesContainer).setVisible(true);
        verify(mSpatialAudioPref).setButtonVisibility(MODE_TRACKED, true);
        verify(mSpatialAudioPref).setCheckedIndex(MODE_OFF);
        verify(mFeatureFactory.metricsFeatureProvider).action(mContext,
                SettingsEnums.ACTION_BLUETOOTH_DEVICE_DETAILS_SPATIAL_AUDIO_TRIGGERED, false);
    }

    @Test
    public void refresh_enabledWithoutTracker_selectsFixedAndHidesTrackedOption() {
        when(mSpatializer.getCompatibleAudioDevices()).thenReturn(List.of(mAvailableDevice));

        mController.refresh();

        verify(mSpatialAudioPref).setCheckedIndex(MODE_FIXED);
        verify(mSpatialAudioPref).setButtonVisibility(MODE_TRACKED, false);
    }

    @Test
    public void refresh_tracksOnlyWhenDeviceAndTrackerAreBothEnabled() {
        when(mSpatializer.getCompatibleAudioDevices()).thenReturn(List.of(mAvailableDevice));
        when(mSpatializer.hasHeadTracker(mAvailableDevice)).thenReturn(true);
        when(mSpatializer.isHeadTrackerEnabled(mAvailableDevice)).thenReturn(true);

        mController.refresh();

        verify(mSpatialAudioPref).setCheckedIndex(MODE_TRACKED);
        verify(mFeatureFactory.metricsFeatureProvider).action(mContext,
                SettingsEnums.ACTION_BLUETOOTH_DEVICE_DETAILS_HEAD_TRACKING_TRIGGERED, true);
    }

    @Test
    public void refresh_otherBluetoothAddressDoesNotEnableThisDevice() {
        when(mSpatializer.getCompatibleAudioDevices()).thenReturn(List.of(
                new AudioDeviceAttributes(AudioDeviceAttributes.ROLE_OUTPUT,
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "00:11:22:33:44:55")));

        mController.refresh();

        verify(mSpatialAudioPref).setCheckedIndex(MODE_OFF);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DETERMINING_SPATIAL_AUDIO_ATTRIBUTES_BY_PROFILE)
    public void refresh_leAudioProfileEnabledForHeadset_useLeAudioHeadsetAttributes() {
        when(mLeAudioProfile.isEnabled(mBluetoothDevice)).thenReturn(true);
        when(mA2dpProfile.isEnabled(mBluetoothDevice)).thenReturn(false);
        when(mAudioManager.getBluetoothAudioDeviceCategory(MAC_ADDRESS))
                .thenReturn(AudioManager.AUDIO_DEVICE_CATEGORY_HEADPHONES);
        when(mSpatializer.isAvailableForDevice(any())).thenReturn(true);

        mController.refresh();
        verify(mSpatializer).hasHeadTracker(new AudioDeviceAttributes(
                AudioDeviceAttributes.ROLE_OUTPUT, AudioDeviceInfo.TYPE_BLE_HEADSET, MAC_ADDRESS));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DETERMINING_SPATIAL_AUDIO_ATTRIBUTES_BY_PROFILE)
    public void refresh_leAudioProfileEnabledForSpeaker_useLeAudioSpeakerAttributes() {
        when(mLeAudioProfile.isEnabled(mBluetoothDevice)).thenReturn(true);
        when(mA2dpProfile.isEnabled(mBluetoothDevice)).thenReturn(false);
        when(mAudioManager.getBluetoothAudioDeviceCategory(MAC_ADDRESS))
                .thenReturn(AudioManager.AUDIO_DEVICE_CATEGORY_SPEAKER);
        when(mSpatializer.isAvailableForDevice(any())).thenReturn(true);

        mController.refresh();
        verify(mSpatializer).hasHeadTracker(new AudioDeviceAttributes(
                AudioDeviceAttributes.ROLE_OUTPUT, AudioDeviceInfo.TYPE_BLE_SPEAKER, MAC_ADDRESS));
    }

    @Test
    public void selectFixed_enablesSpatialWithoutWritingUnsupportedTracker() {
        mController.selectMode(MODE_FIXED);

        verify(mSpatializer).addCompatibleAudioDevice(mAvailableDevice);
        verify(mSpatializer, never()).setHeadTrackerEnabled(anyBoolean(), any());
        verify(mFeatureFactory.metricsFeatureProvider).action(mContext,
                SettingsEnums.ACTION_BLUETOOTH_DEVICE_DETAILS_SPATIAL_AUDIO_TOGGLE_CLICKED, true);
    }

    @Test
    public void selectFixed_disablesTrackerWithoutChangingSpatialAudio() {
        when(mSpatializer.getCompatibleAudioDevices()).thenReturn(List.of(mAvailableDevice));
        when(mSpatializer.hasHeadTracker(mAvailableDevice)).thenReturn(true);
        when(mSpatializer.isHeadTrackerEnabled(mAvailableDevice)).thenReturn(true);

        mController.selectMode(MODE_FIXED);

        verify(mSpatializer).setHeadTrackerEnabled(false, mAvailableDevice);
        verify(mSpatializer, never()).addCompatibleAudioDevice(any());
        verify(mSpatializer, never()).removeCompatibleAudioDevice(any());
    }

    @Test
    public void selectTracked_enablesSpatialAndTracker() {
        when(mSpatializer.hasHeadTracker(mAvailableDevice)).thenReturn(true);

        mController.selectMode(MODE_TRACKED);

        verify(mSpatializer).addCompatibleAudioDevice(mAvailableDevice);
        verify(mSpatializer).setHeadTrackerEnabled(true, mAvailableDevice);
        verify(mFeatureFactory.metricsFeatureProvider).action(mContext,
                SettingsEnums.ACTION_BLUETOOTH_DEVICE_DETAILS_HEAD_TRACKING_TOGGLE_CLICKED, true);
    }

    @Test
    public void selectTracked_withoutFrameworkTracker_doesNotChangeEitherSetting() {
        mController.selectMode(MODE_TRACKED);

        verify(mSpatializer, never()).addCompatibleAudioDevice(any());
        verify(mSpatializer, never()).setHeadTrackerEnabled(anyBoolean(), any());
        verify(mSpatialAudioPref).setCheckedIndex(MODE_OFF);
    }

    @Test
    public void selectOff_disablesSpatialAndTracker() {
        when(mSpatializer.getCompatibleAudioDevices()).thenReturn(List.of(mAvailableDevice));
        when(mSpatializer.hasHeadTracker(mAvailableDevice)).thenReturn(true);
        when(mSpatializer.isHeadTrackerEnabled(mAvailableDevice)).thenReturn(true);

        mController.selectMode(MODE_OFF);

        verify(mSpatializer).setHeadTrackerEnabled(false, mAvailableDevice);
        verify(mSpatializer).removeCompatibleAudioDevice(mAvailableDevice);
    }
}
