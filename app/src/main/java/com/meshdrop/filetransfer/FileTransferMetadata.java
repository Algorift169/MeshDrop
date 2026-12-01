package com.meshdrop.filetransfer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class FileTransferMetadata {
    public final int protocolVersion;
    @NonNull public final String transferId;
    @NonNull public final String conversationId;
    @NonNull public final String senderPeerId;
    @NonNull public final String receiverPeerId;
    @NonNull public final String fileName;
    @NonNull public final String mimeType;
    public final long fileSize;
    public final long timestamp;
    @Nullable public final String payloadId;

    public FileTransferMetadata(int protocolVersion,
                                @NonNull String transferId,
                                @NonNull String conversationId,
                                @NonNull String senderPeerId,
                                @NonNull String receiverPeerId,
                                @NonNull String fileName,
                                @NonNull String mimeType,
                                long fileSize,
                                long timestamp,
                                @Nullable String payloadId) {
        this.protocolVersion = protocolVersion;
        this.transferId = transferId;
        this.conversationId = conversationId;
        this.senderPeerId = senderPeerId;
        this.receiverPeerId = receiverPeerId;
        this.fileName = fileName;
        this.mimeType = mimeType;
        this.fileSize = fileSize;
        this.timestamp = timestamp;
        this.payloadId = payloadId;
    }
}
