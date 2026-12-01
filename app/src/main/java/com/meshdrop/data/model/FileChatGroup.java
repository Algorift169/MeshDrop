package com.meshdrop.data.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

public final class FileChatGroup {
    @NonNull public final String conversationId;
    @NonNull public final String peerName;
    @NonNull public final List<SharedFile> files;

    public FileChatGroup(@NonNull String conversationId,
                         @NonNull String peerName,
                         @NonNull List<SharedFile> files) {
        this.conversationId = conversationId;
        this.peerName = peerName;
        this.files = new ArrayList<>(files);
    }
}
