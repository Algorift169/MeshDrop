package com.meshdrop.messaging;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.meshdrop.data.model.PeerProfile;

public final class PeerProfileStore {
    private static final String PREFERENCES_NAME = "peer_profiles";

    private PeerProfileStore() {}

    public static void save(@NonNull Context context,
                            @NonNull String userId,
                            @NonNull String username,
                            @Nullable String bio,
                            @Nullable String phoneNumber) {
        context.getApplicationContext().getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(key(userId, "username"), username)
                .putString(key(userId, "bio"), bio == null ? "" : bio)
                .putString(key(userId, "phone"), phoneNumber == null ? "" : phoneNumber)
                .apply();
    }

    @Nullable
    public static PeerProfile get(@NonNull Context context, @NonNull String userId) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
        String username = preferences.getString(key(userId, "username"), "");
        if (username == null || username.trim().isEmpty()) return null;
        String bio = preferences.getString(key(userId, "bio"), "");
        String phone = preferences.getString(key(userId, "phone"), "");
        return new PeerProfile(userId, username,
                bio == null || bio.trim().isEmpty() ? null : bio,
                phone == null || phone.trim().isEmpty() ? null : phone);
    }

    @NonNull
    private static String key(@NonNull String userId, @NonNull String field) {
        return "profile:" + userId + ':' + field;
    }
}
