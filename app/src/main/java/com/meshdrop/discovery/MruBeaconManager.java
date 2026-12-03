package com.meshdrop.discovery;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Build;
import android.os.ParcelUuid;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.UUID;

public final class MruBeaconManager {
    public interface Listener {
        void onRssiSample(@NonNull String sessionToken, int rssi);
    }

    private static final String TAG = "MruBeacon";
    private static final String NAME_PREFIX = "MD1:";
    private static final int TOKEN_BYTES = 9;
    private static final int TOKEN_VERSION = 1;
    private static final int MAX_ENDPOINT_NAME_BYTES = 32;
    private static final ParcelUuid SERVICE_UUID = new ParcelUuid(
            UUID.fromString("a7d34e12-7c19-4b6a-9b20-4f2e8c610001"));

    private final BluetoothAdapter bluetoothAdapter;
    @Nullable private BluetoothLeScanner scanner;
    @Nullable private BluetoothLeAdvertiser advertiser;
    @Nullable private ScanCallback scanCallback;
    @Nullable private AdvertiseCallback advertiseCallback;
    @Nullable private Listener listener;
    @Nullable private String activeToken;
    private boolean scanning;
    private boolean advertising;

    public MruBeaconManager(@NonNull Context context) {
        BluetoothManager bluetoothManager = context.getApplicationContext()
                .getSystemService(BluetoothManager.class);
        bluetoothAdapter = bluetoothManager == null ? null : bluetoothManager.getAdapter();
    }

    @NonNull
    public static String createSessionToken() {
        byte[] token = new byte[TOKEN_BYTES];
        token[0] = TOKEN_VERSION;
        byte[] randomPart = new byte[TOKEN_BYTES - 1];
        new SecureRandom().nextBytes(randomPart);
        System.arraycopy(randomPart, 0, token, 1, randomPart.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
    }

    @NonNull
    static String createNearbyEndpointName(@NonNull String displayName,
                                           @NonNull String sessionToken) {
        byte[] tokenBytes = decodeToken(sessionToken);
        if (tokenBytes == null) {
            throw new IllegalArgumentException("Invalid MRU session token");
        }
        String prefix = NAME_PREFIX + sessionToken + ":";
        StringBuilder result = new StringBuilder(prefix);
        int byteLength = prefix.getBytes(StandardCharsets.UTF_8).length;
        String name = displayName.trim();
        for (int offset = 0; offset < name.length();) {
            int codePoint = name.codePointAt(offset);
            String character = new String(Character.toChars(codePoint));
            int characterBytes = character.getBytes(StandardCharsets.UTF_8).length;
            if (byteLength + characterBytes > MAX_ENDPOINT_NAME_BYTES) break;
            result.append(character);
            byteLength += characterBytes;
            offset += Character.charCount(codePoint);
        }
        if (result.length() == prefix.length()) result.append("MeshDrop");
        return result.toString();
    }

    @Nullable
    static String getSessionToken(@NonNull String endpointName) {
        if (!endpointName.startsWith(NAME_PREFIX)) return null;
        int tokenStart = NAME_PREFIX.length();
        int tokenEnd = tokenStart + 12;
        if (endpointName.length() <= tokenEnd || endpointName.charAt(tokenEnd) != ':') {
            return null;
        }
        String token = endpointName.substring(tokenStart, tokenEnd);
        return decodeToken(token) == null ? null : token;
    }

    @NonNull
    static String getDisplayName(@NonNull String endpointName) {
        String token = getSessionToken(endpointName);
        if (token == null) return endpointName;
        return endpointName.substring(NAME_PREFIX.length() + token.length() + 1).trim();
    }

    public void start(@NonNull String sessionToken,
                      boolean scan,
                      boolean advertise,
                      @NonNull Listener callback) {
        byte[] tokenBytes = decodeToken(sessionToken);
        if (tokenBytes == null) {
            throw new IllegalArgumentException("Invalid MRU session token");
        }
        if (sessionToken.equals(activeToken) && listener == callback
            && scanning == scan && advertising == advertise) return;
        stop();
        activeToken = sessionToken;
        listener = callback;
        if (scan) startScanning();
        if (advertise) startAdvertising(tokenBytes);
    }

    public void stop() {
        if (bluetoothAdapter != null) {
            if (scanning && scanner != null && scanCallback != null) {
                try {
                    scanner.stopScan(scanCallback);
                } catch (SecurityException error) {
                    Log.w(TAG, "Bluetooth scan permission was revoked", error);
                }
            }
            if (advertising && advertiser != null && advertiseCallback != null) {
                try {
                    advertiser.stopAdvertising(advertiseCallback);
                } catch (SecurityException error) {
                    Log.w(TAG, "Bluetooth advertising permission was revoked", error);
                }
            }
        }
        scanning = false;
        advertising = false;
        scanner = null;
        advertiser = null;
        scanCallback = null;
        advertiseCallback = null;
        listener = null;
        activeToken = null;
    }

    private void startScanning() {
        if (bluetoothAdapter == null) return;
        try {
            scanner = bluetoothAdapter.getBluetoothLeScanner();
            if (scanner == null) return;
            scanCallback = new ScanCallback() {
                @Override
                public void onScanResult(int callbackType, @NonNull ScanResult result) {
                    reportRssi(result);
                }

                @Override
                public void onBatchScanResults(@NonNull java.util.List<ScanResult> results) {
                    for (ScanResult result : results) reportRssi(result);
                }

                @Override
                public void onScanFailed(int errorCode) {
                    Log.w(TAG, "Bluetooth RSSI scan failed: " + errorCode);
                }
            };
                ScanFilter filter = new ScanFilter.Builder()
                    .setServiceData(SERVICE_UUID, new byte[] {(byte) TOKEN_VERSION})
                    .build();
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                    .build();
            scanner.startScan(Collections.singletonList(filter), settings, scanCallback);
            scanning = true;
        } catch (SecurityException error) {
            Log.w(TAG, "Bluetooth scan permission is unavailable", error);
        } catch (RuntimeException error) {
            Log.w(TAG, "Bluetooth RSSI scan could not start", error);
        }
    }

    private void startAdvertising(byte[] tokenBytes) {
        if (bluetoothAdapter == null) return;
        try {
            advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
            if (advertiser == null) return;
            AdvertiseSettings.Builder settingsBuilder = new AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                    .setTimeout(0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                settingsBuilder.setConnectable(false);
            }
            AdvertiseData data = new AdvertiseData.Builder()
                    .addServiceData(SERVICE_UUID, tokenBytes)
                    .setIncludeDeviceName(false)
                    .setIncludeTxPowerLevel(false)
                    .build();
            advertiseCallback = new AdvertiseCallback() {
                @Override
                public void onStartSuccess(@NonNull AdvertiseSettings settingsInEffect) {
                    advertising = true;
                }

                @Override
                public void onStartFailure(int errorCode) {
                    advertising = false;
                    Log.w(TAG, "Bluetooth RSSI beacon failed: " + errorCode);
                }
            };
            advertiser.startAdvertising(settingsBuilder.build(), data, advertiseCallback);
            advertising = true;
        } catch (SecurityException error) {
            Log.w(TAG, "Bluetooth advertising permission is unavailable", error);
        } catch (RuntimeException error) {
            Log.w(TAG, "Bluetooth RSSI beacon could not start", error);
        }
    }

    private void reportRssi(@NonNull ScanResult result) {
        ScanRecord record = result.getScanRecord();
        if (record == null) return;
        byte[] tokenBytes = record.getServiceData(SERVICE_UUID);
        if (tokenBytes == null || tokenBytes.length != TOKEN_BYTES
            || tokenBytes[0] != TOKEN_VERSION) return;
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        Listener currentListener = listener;
        if (currentListener != null) currentListener.onRssiSample(token, result.getRssi());
    }

    @Nullable
    private static byte[] decodeToken(@NonNull String token) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(token);
                return decoded.length == TOKEN_BYTES && decoded[0] == TOKEN_VERSION
                    ? decoded : null;
        } catch (IllegalArgumentException error) {
            return null;
        }
    }
}