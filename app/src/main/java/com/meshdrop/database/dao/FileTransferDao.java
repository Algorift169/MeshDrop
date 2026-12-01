package com.meshdrop.database.dao;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.meshdrop.database.MeshDropDatabase;
import com.meshdrop.database.entity.FileTransferEntity;

import java.util.ArrayList;
import java.util.List;

public final class FileTransferDao {
    private final MeshDropDatabase database;

    public FileTransferDao(@NonNull MeshDropDatabase database) {
        this.database = database;
    }

    public long insertOrIgnore(@NonNull FileTransferEntity transfer) {
        return database.getWritableDatabase().insertWithOnConflict(
                MeshDropDatabase.TABLE_FILE_TRANSFERS, null, valuesFor(transfer),
                SQLiteDatabase.CONFLICT_IGNORE);
    }

    public int update(@NonNull FileTransferEntity transfer) {
        return database.getWritableDatabase().update(
                MeshDropDatabase.TABLE_FILE_TRANSFERS, valuesFor(transfer),
                MeshDropDatabase.COLUMN_FILE_TRANSFER_ID + " = ?",
                new String[] {transfer.transferId});
    }

    public int updateStatusAndProgress(@NonNull String transferId,
                                      @NonNull String status,
                                      long transferredBytes,
                                      @Nullable String payloadId,
                                      @Nullable String localUri) {
        ContentValues values = new ContentValues();
        values.put(MeshDropDatabase.COLUMN_FILE_TRANSFER_STATUS, status);
        values.put(MeshDropDatabase.COLUMN_FILE_TRANSFER_BYTES, transferredBytes);
        if (payloadId != null) values.put(MeshDropDatabase.COLUMN_FILE_PAYLOAD_ID, payloadId);
        if (localUri != null) values.put(MeshDropDatabase.COLUMN_FILE_LOCAL_URI, localUri);
        return database.getWritableDatabase().update(
                MeshDropDatabase.TABLE_FILE_TRANSFERS, values,
                MeshDropDatabase.COLUMN_FILE_TRANSFER_ID + " = ?",
                new String[] {transferId});
    }

    @Nullable
    public FileTransferEntity getByTransferId(@NonNull String transferId) {
        try (Cursor cursor = database.getReadableDatabase().query(
                MeshDropDatabase.TABLE_FILE_TRANSFERS, columns,
                MeshDropDatabase.COLUMN_FILE_TRANSFER_ID + " = ?",
                new String[] {transferId}, null, null, null, "1")) {
            return cursor.moveToFirst() ? entityFrom(cursor) : null;
        }
    }

    @NonNull
    public List<FileTransferEntity> getForConversation(@NonNull String conversationId) {
        List<FileTransferEntity> transfers = new ArrayList<>();
        try (Cursor cursor = database.getReadableDatabase().query(
                MeshDropDatabase.TABLE_FILE_TRANSFERS, columns,
                MeshDropDatabase.COLUMN_FILE_CONVERSATION_ID + " = ?",
                new String[] {conversationId}, null, null,
                MeshDropDatabase.COLUMN_FILE_TIMESTAMP + " DESC, "
                        + MeshDropDatabase.COLUMN_FILE_TRANSFER_ID + " DESC")) {
            while (cursor.moveToNext()) transfers.add(entityFrom(cursor));
        }
        return transfers;
    }

    @NonNull
    public List<FileTransferEntity> getCompletedForConversation(@NonNull String conversationId) {
        List<FileTransferEntity> transfers = new ArrayList<>();
        try (Cursor cursor = database.getReadableDatabase().query(
                MeshDropDatabase.TABLE_FILE_TRANSFERS, columns,
                MeshDropDatabase.COLUMN_FILE_CONVERSATION_ID + " = ? AND "
                        + MeshDropDatabase.COLUMN_FILE_TRANSFER_STATUS + " = ?",
                new String[] {conversationId, "COMPLETED"}, null, null,
                MeshDropDatabase.COLUMN_FILE_TIMESTAMP + " DESC")) {
            while (cursor.moveToNext()) transfers.add(entityFrom(cursor));
        }
        return transfers;
    }

    @NonNull
    public List<FileTransferEntity> getAll() {
        List<FileTransferEntity> transfers = new ArrayList<>();
        try (Cursor cursor = database.getReadableDatabase().query(
                MeshDropDatabase.TABLE_FILE_TRANSFERS, columns, null, null, null, null,
                MeshDropDatabase.COLUMN_FILE_TIMESTAMP + " DESC")) {
            while (cursor.moveToNext()) transfers.add(entityFrom(cursor));
        }
        return transfers;
    }

    public int delete(@NonNull String transferId) {
        return database.getWritableDatabase().delete(
                MeshDropDatabase.TABLE_FILE_TRANSFERS,
                MeshDropDatabase.COLUMN_FILE_TRANSFER_ID + " = ?",
                new String[] {transferId});
    }

    private static final String[] columns = new String[] {
            MeshDropDatabase.COLUMN_FILE_TRANSFER_ID,
            MeshDropDatabase.COLUMN_FILE_CONVERSATION_ID,
            MeshDropDatabase.COLUMN_FILE_SENDER_ID,
            MeshDropDatabase.COLUMN_FILE_RECEIVER_ID,
            MeshDropDatabase.COLUMN_FILE_NAME,
            MeshDropDatabase.COLUMN_FILE_MIME_TYPE,
            MeshDropDatabase.COLUMN_FILE_SIZE,
            MeshDropDatabase.COLUMN_FILE_TRANSFER_BYTES,
            MeshDropDatabase.COLUMN_FILE_TIMESTAMP,
            MeshDropDatabase.COLUMN_FILE_TRANSFER_STATUS,
            MeshDropDatabase.COLUMN_FILE_OUTGOING,
            MeshDropDatabase.COLUMN_FILE_LOCAL_URI,
            MeshDropDatabase.COLUMN_FILE_PAYLOAD_ID
    };

    private ContentValues valuesFor(@NonNull FileTransferEntity transfer) {
        ContentValues values = new ContentValues();
        values.put(MeshDropDatabase.COLUMN_FILE_TRANSFER_ID, transfer.transferId);
        values.put(MeshDropDatabase.COLUMN_FILE_CONVERSATION_ID, transfer.conversationId);
        values.put(MeshDropDatabase.COLUMN_FILE_SENDER_ID, transfer.senderPeerId);
        values.put(MeshDropDatabase.COLUMN_FILE_RECEIVER_ID, transfer.receiverPeerId);
        values.put(MeshDropDatabase.COLUMN_FILE_NAME, transfer.fileName);
        values.put(MeshDropDatabase.COLUMN_FILE_MIME_TYPE, transfer.mimeType);
        values.put(MeshDropDatabase.COLUMN_FILE_SIZE, transfer.fileSize);
        values.put(MeshDropDatabase.COLUMN_FILE_TRANSFER_BYTES, transfer.transferredBytes);
        values.put(MeshDropDatabase.COLUMN_FILE_TIMESTAMP, transfer.timestamp);
        values.put(MeshDropDatabase.COLUMN_FILE_TRANSFER_STATUS, transfer.status);
        values.put(MeshDropDatabase.COLUMN_FILE_OUTGOING, transfer.outgoing ? 1 : 0);
        values.put(MeshDropDatabase.COLUMN_FILE_LOCAL_URI, transfer.localUri);
        values.put(MeshDropDatabase.COLUMN_FILE_PAYLOAD_ID, transfer.payloadId);
        return values;
    }

    private FileTransferEntity entityFrom(@NonNull Cursor cursor) {
        return new FileTransferEntity(
                cursor.getString(0), cursor.getString(1), cursor.getString(2),
                cursor.getString(3), cursor.getString(4), cursor.getString(5),
                cursor.getLong(6), cursor.getLong(7), cursor.getLong(8),
                cursor.getString(9), cursor.getInt(10) != 0,
                cursor.isNull(11) ? null : cursor.getString(11),
                cursor.isNull(12) ? null : cursor.getString(12));
    }
}
