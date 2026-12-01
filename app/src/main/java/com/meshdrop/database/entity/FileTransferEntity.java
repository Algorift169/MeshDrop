package com.meshdrop.database.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class FileTransferEntity {
    @NonNull public final String transferId;
    @NonNull public final String conversationId;
    @NonNull public final String senderPeerId;
    @NonNull public final String receiverPeerId;
    @NonNull public final String fileName;
    @NonNull public final String mimeType;
    public final long fileSize;
    public final long transferredBytes;
    public final long timestamp;
    @NonNull public final String status;
    public final boolean outgoing;
    @Nullable public final String localUri;
    @Nullable public final String payloadId;

    public FileTransferEntity(@NonNull String transferId,
                              @NonNull String conversationId,
                              @NonNull String senderPeerId,
                              @NonNull String receiverPeerId,
                              @NonNull String fileName,
                              @NonNull String mimeType,
                              long fileSize,
                              long transferredBytes,
                              long timestamp,
                              @NonNull String status,
                              boolean outgoing,
                              @Nullable String localUri,
                              @Nullable String payloadId) {
        this.transferId = transferId;
        this.conversationId = conversationId;
        this.senderPeerId = senderPeerId;
        this.receiverPeerId = receiverPeerId;
        this.fileName = fileName;
        this.mimeType = mimeType;
        this.fileSize = fileSize;
        this.transferredBytes = transferredBytes;
        this.timestamp = timestamp;
        this.status = status;
        this.outgoing = outgoing;
        this.localUri = localUri;
        this.payloadId = payloadId;
    }
}
