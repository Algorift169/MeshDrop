package com.meshdrop.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class PeerProfile {
    @NonNull public final String userId;
    @NonNull public final String username;
    @Nullable public final String bio;
    @Nullable public final String phoneNumber;

    public PeerProfile(@NonNull String userId,
                       @NonNull String username,
                       @Nullable String bio,
                       @Nullable String phoneNumber) {
        this.userId = userId;
        this.username = username;
        this.bio = bio;
        this.phoneNumber = phoneNumber;
    }
}
