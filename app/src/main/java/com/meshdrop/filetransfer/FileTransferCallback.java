package com.meshdrop.filetransfer;

import androidx.annotation.NonNull;

import com.meshdrop.data.model.FileTransfer;

public interface FileTransferCallback {
    default void onIncomingOffer(@NonNull FileTransfer transfer) {}
    default void onTransferUpdated(@NonNull FileTransfer transfer) {}
    default void onTransferCompleted(@NonNull FileTransfer transfer) {}
    default void onTransferFailed(@NonNull String transferId,
                                  @NonNull String reason) {}
}
