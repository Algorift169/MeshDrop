package com.meshdrop.database.repository;

import androidx.annotation.NonNull;

import com.meshdrop.data.model.FileChatGroup;
import com.meshdrop.data.model.FileTransfer;

import java.util.List;

public interface FileTransferRepository {
    void upsert(@NonNull FileTransfer transfer, @NonNull Callback<FileTransfer> callback);
    void updateStatus(@NonNull String transferId, @NonNull String status,
                      long transferredBytes, @NonNull Callback<Void> callback);
    void updateStatusAndLocation(@NonNull String transferId, @NonNull String status,
                                 long transferredBytes, String payloadId,
                                 String localUri, @NonNull Callback<Void> callback);
    void getByTransferId(@NonNull String transferId, @NonNull Callback<FileTransfer> callback);
    void getForConversation(@NonNull String conversationId, @NonNull Callback<List<FileTransfer>> callback);
    void getFileChatGroups(@NonNull Callback<List<FileChatGroup>> callback);
    void delete(@NonNull String transferId, @NonNull Callback<Void> callback);

    interface Callback<T> {
        void onSuccess(T result);
        void onError(@NonNull Exception error);
    }
}
