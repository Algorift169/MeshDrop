package com.meshdrop.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class FileTransfer {
    @NonNull public final String transferId;
    @NonNull public final String conversationId;
    @NonNull public final String senderPeerId;
    @NonNull public final String receiverPeerId;
    @NonNull public final String fileName;
    @NonNull public final String mimeType;
    public final long fileSize;
    public final long transferredBytes;
    public final long timestamp;
    @NonNull public final FileTransferStatus status;
    public final boolean outgoing;
    @Nullable public final String localUri;
    @Nullable public final String payloadId;

    public FileTransfer(@NonNull String transferId,
                        @NonNull String conversationId,
                        @NonNull String senderPeerId,
                        @NonNull String receiverPeerId,
                        @NonNull String fileName,
                        @NonNull String mimeType,
                        long fileSize,
                        long transferredBytes,
                        long timestamp,
                        @NonNull FileTransferStatus status,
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

    public int progressPercent() {
        if (fileSize <= 0) return status == FileTransferStatus.COMPLETED ? 100 : 0;
        return (int) Math.min(100, Math.max(0, transferredBytes * 100L / fileSize));
    }
}
