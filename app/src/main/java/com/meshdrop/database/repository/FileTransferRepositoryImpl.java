package com.meshdrop.database.repository;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.meshdrop.data.model.FileChatGroup;
import com.meshdrop.data.model.FileTransfer;
import com.meshdrop.data.model.FileTransferStatus;
import com.meshdrop.data.model.SharedFile;
import com.meshdrop.database.MeshDropDatabase;
import com.meshdrop.database.dao.ConversationDao;
import com.meshdrop.database.dao.FileTransferDao;
import com.meshdrop.database.entity.ConversationEntity;
import com.meshdrop.database.entity.FileTransferEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FileTransferRepositoryImpl implements FileTransferRepository {
    private static volatile FileTransferRepositoryImpl instance;
    private final MeshDropDatabase database;
    private final ConversationDao conversationDao;
    private final FileTransferDao transferDao;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FileTransferRepositoryImpl(@NonNull Context context) {
        database = MeshDropDatabase.getInstance(context);
        conversationDao = new ConversationDao(database);
        transferDao = new FileTransferDao(database);
    }

    @NonNull
    public static FileTransferRepositoryImpl getInstance(@NonNull Context context) {
        FileTransferRepositoryImpl current = instance;
        if (current == null) {
            synchronized (FileTransferRepositoryImpl.class) {
                current = instance;
                if (current == null) {
                    current = new FileTransferRepositoryImpl(context.getApplicationContext());
                    instance = current;
                }
            }
        }
        return current;
    }

    @Override
    public void upsert(@NonNull FileTransfer transfer, @NonNull Callback<FileTransfer> callback) {
        execute(() -> {
            SQLiteDatabase sqlite = database.getWritableDatabase();
            sqlite.beginTransaction();
            try {
                if (conversationDao.getByPeerId(transfer.conversationId) == null) {
                    conversationDao.insertIfMissing(new ConversationEntity(
                            transfer.conversationId, transfer.conversationId, transfer.timestamp));
                }
                transferDao.insertOrIgnore(entityFrom(transfer));
                transferDao.update(entityFrom(transfer));
                sqlite.setTransactionSuccessful();
                return transfer;
            } finally {
                sqlite.endTransaction();
            }
        }, callback);
    }

    @Override
    public void updateStatus(@NonNull String transferId, @NonNull String status,
                             long transferredBytes, @NonNull Callback<Void> callback) {
        execute(() -> {
            transferDao.updateStatusAndProgress(transferId, status, transferredBytes, null, null);
            return null;
        }, callback);
    }

    @Override
    public void updateStatusAndLocation(@NonNull String transferId, @NonNull String status,
                                        long transferredBytes, String payloadId,
                                        String localUri, @NonNull Callback<Void> callback) {
        execute(() -> {
            transferDao.updateStatusAndProgress(transferId, status, transferredBytes,
                    payloadId, localUri);
            return null;
        }, callback);
    }

    @Override
    public void getByTransferId(@NonNull String transferId,
                                @NonNull Callback<FileTransfer> callback) {
        execute(() -> {
            FileTransferEntity entity = transferDao.getByTransferId(transferId);
            return entity == null ? null : transferFrom(entity);
        }, callback);
    }

    @Override
    public void getForConversation(@NonNull String conversationId,
                                   @NonNull Callback<List<FileTransfer>> callback) {
        execute(() -> {
            List<FileTransferEntity> entities = transferDao.getForConversation(conversationId);
            List<FileTransfer> transfers = new ArrayList<>(entities.size());
            for (FileTransferEntity entity : entities) transfers.add(transferFrom(entity));
            return transfers;
        }, callback);
    }

    @Override
    public void getFileChatGroups(@NonNull Callback<List<FileChatGroup>> callback) {
        execute(() -> {
            List<ConversationEntity> conversations = conversationDao.getAll();
            List<FileChatGroup> groups = new ArrayList<>(conversations.size());
            for (ConversationEntity conversation : conversations) {
                List<FileTransferEntity> completed = transferDao
                        .getCompletedForConversation(conversation.conversationId);
                List<SharedFile> sharedFiles = new ArrayList<>(completed.size());
                for (FileTransferEntity entity : completed) {
                    sharedFiles.add(new SharedFile(entity.transferId, entity.conversationId,
                            entity.fileName, entity.mimeType, entity.fileSize,
                            entity.timestamp, entity.outgoing, entity.localUri));
                }
                groups.add(new FileChatGroup(conversation.conversationId,
                        conversation.peerUsername, sharedFiles));
            }
            return groups;
        }, callback);
    }

    @Override
    public void delete(@NonNull String transferId, @NonNull Callback<Void> callback) {
        execute(() -> {
            FileTransferEntity entity = transferDao.getByTransferId(transferId);
            if (entity != null && entity.localUri != null) {
                try {
                    android.net.Uri uri = android.net.Uri.parse(entity.localUri);
                    if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                        new java.io.File(uri.getPath()).delete();
                    }
                } catch (RuntimeException ignored) {}
            }
            transferDao.delete(transferId);
            return null;
        }, callback);
    }

    private FileTransferEntity entityFrom(@NonNull FileTransfer transfer) {
        return new FileTransferEntity(transfer.transferId, transfer.conversationId,
                transfer.senderPeerId, transfer.receiverPeerId, transfer.fileName,
                transfer.mimeType, transfer.fileSize, transfer.transferredBytes,
                transfer.timestamp, transfer.status.name(), transfer.outgoing,
                transfer.localUri, transfer.payloadId);
    }

    private FileTransfer transferFrom(@NonNull FileTransferEntity entity) {
        FileTransferStatus status;
        try {
            status = FileTransferStatus.valueOf(entity.status);
        } catch (IllegalArgumentException error) {
            status = FileTransferStatus.FAILED;
        }
        return new FileTransfer(entity.transferId, entity.conversationId,
                entity.senderPeerId, entity.receiverPeerId, entity.fileName,
                entity.mimeType, entity.fileSize, entity.transferredBytes,
                entity.timestamp, status, entity.outgoing, entity.localUri,
                entity.payloadId);
    }

    private <T> void execute(@NonNull Callable<T> operation,
                             @NonNull Callback<T> callback) {
        executor.execute(() -> {
            try {
                T result = operation.call();
                mainHandler.post(() -> callback.onSuccess(result));
            } catch (Exception error) {
                mainHandler.post(() -> callback.onError(error));
            }
        });
    }
}
