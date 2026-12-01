package com.meshdrop.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class SharedFile {
    @NonNull public final String transferId;
    @NonNull public final String conversationId;
    @NonNull public final String fileName;
    @NonNull public final String mimeType;
    public final long fileSize;
    public final long timestamp;
    public final boolean outgoing;
    @Nullable public final String localUri;

    public SharedFile(@NonNull String transferId,
                      @NonNull String conversationId,
                      @NonNull String fileName,
                      @NonNull String mimeType,
                      long fileSize,
                      long timestamp,
                      boolean outgoing,
                      @Nullable String localUri) {
        this.transferId = transferId;
        this.conversationId = conversationId;
        this.fileName = fileName;
        this.mimeType = mimeType;
        this.fileSize = fileSize;
        this.timestamp = timestamp;
        this.outgoing = outgoing;
        this.localUri = localUri;
    }
}
