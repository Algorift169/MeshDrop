package com.meshdrop.filetransfer;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.meshdrop.data.model.FileTransfer;
import com.meshdrop.data.model.FileTransferStatus;
import com.meshdrop.database.repository.FileTransferRepository;
import com.meshdrop.database.repository.FileTransferRepositoryImpl;
import com.meshdrop.messaging.ChatNotifications;
import com.meshdrop.messaging.PeerIdentityManager;
import com.meshdrop.data.model.PeerIdentity;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

public final class FileTransferManager {
    private static final String TAG = "FileTransfer";
    private final Context appContext;
    private final ConnectionsClient connectionsClient;
    private final FileStorageManager storageManager;
    private final FileTransferRepository repository;
    private final CopyOnWriteArraySet<FileTransferCallback> callbacks = new CopyOnWriteArraySet<>();
    private final Map<String, String> endpointByPeerId;
    private final PeerIdentityManager peerIdentityManager;
    private final Map<String, FileTransfer> transfersById = new ConcurrentHashMap<>();
    private final Map<Long, String> transferByPayloadId = new ConcurrentHashMap<>();
    private final Map<String, Long> payloadIdByTransferId = new ConcurrentHashMap<>();
    private final Map<Long, String> pendingPayloadEndpoints = new ConcurrentHashMap<>();
    private final Map<Long, Payload> incomingPayloadsById = new ConcurrentHashMap<>();
    private final Map<Long, PayloadTransferUpdate> pendingSuccessUpdates = new ConcurrentHashMap<>();

    public FileTransferManager(@NonNull Context context,
                               @NonNull ConnectionsClient connectionsClient,
                               @NonNull Map<String, String> endpointByPeerId,
                               @NonNull PeerIdentityManager peerIdentityManager) {
        appContext = context.getApplicationContext();
        this.connectionsClient = connectionsClient;
        this.endpointByPeerId = endpointByPeerId;
        this.peerIdentityManager = peerIdentityManager;
        storageManager = new FileStorageManager(appContext);
        repository = FileTransferRepositoryImpl.getInstance(appContext);
    }

    public void addCallback(@NonNull FileTransferCallback callback) {
        callbacks.add(callback);
    }

    public void removeCallback(@NonNull FileTransferCallback callback) {
        callbacks.remove(callback);
    }

    public void startOutgoing(@NonNull String localPeerId,
                              @NonNull String peerUserId,
                              @NonNull Uri sourceUri,
                              @Nullable String displayNameHint) {
        String endpointId = endpointByPeerId.get(peerUserId);
        if (endpointId == null) {
            notifyFailure(UUID.randomUUID().toString(), "Peer is disconnected");
            return;
        }
        try {
            FileStorageManager.FileInfo info = storageManager.inspect(sourceUri);
            File staged = storageManager.importOutgoing(sourceUri, info.displayName);
            if (staged.length() != info.size) {
                staged.delete();
                notifyFailure(UUID.randomUUID().toString(), "Staged file size changed");
                return;
            }
            String transferId = UUID.randomUUID().toString();
            FileTransfer transfer = new FileTransfer(
                    transferId, peerUserId, localPeerId, peerUserId,
                    info.displayName, info.mimeType, info.size, 0,
                    System.currentTimeMillis(), FileTransferStatus.WAITING_FOR_ACCEPTANCE,
                    true, Uri.fromFile(staged).toString(), null);
            persistAndNotify(transfer);
            FileTransferMetadata metadata = metadataFor(transfer);
            sendControl(endpointId, FileTransferProtocol.ControlType.FILE_OFFER,
                    metadata, "Offer");
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Could not stage outgoing file", error);
            notifyFailure(UUID.randomUUID().toString(),
                    error.getMessage() == null ? "Could not stage the file" : error.getMessage());
        }
    }

    public void receiveControl(@NonNull String endpointId,
                               @NonNull FileTransferProtocol.DecodedControl control,
                               @NonNull String localPeerId) {
        FileTransferMetadata metadata = control.metadata;
        String expectedPeer = control.type == FileTransferProtocol.ControlType.FILE_OFFER
                || control.type == FileTransferProtocol.ControlType.FILE_REJECT
                || control.type == FileTransferProtocol.ControlType.FILE_CANCELLED
                || control.type == FileTransferProtocol.ControlType.FILE_COMPLETED
                || control.type == FileTransferProtocol.ControlType.FILE_FAILED
                ? metadata.senderPeerId
                : metadata.receiverPeerId;
        if (!endpointByPeerId.containsValue(endpointId)
                || metadata.receiverPeerId == null
                || !metadata.receiverPeerId.equals(localPeerId)
                && control.type == FileTransferProtocol.ControlType.FILE_OFFER
                && !endpointByPeerId.containsKey(metadata.senderPeerId)) {
            return;
        }

        switch (control.type) {
            case FILE_OFFER:
                receiveOffer(endpointId, metadata, localPeerId);
                break;
            case FILE_ACCEPT:
                acceptControl(endpointId, metadata);
                break;
            case FILE_REJECT:
                rejectControl(metadata);
                break;
            case FILE_READY:
                readyControl(endpointId, metadata);
                break;
            case FILE_COMPLETED:
                completeControl(metadata);
                break;
            case FILE_FAILED:
                failControl(metadata, control.detail);
                break;
            case FILE_CANCELLED:
                cancelControl(metadata);
                break;
        }
    }

    private Map<String, com.meshdrop.data.model.PeerIdentity> peerIdentitySnapshot() {
        return java.util.Collections.emptyMap();
    }

    public void acceptIncoming(@NonNull String transferId) {
        FileTransfer transfer = transfersById.get(transferId);
        if (transfer == null) {
            repository.getByTransferId(transferId, new FileTransferRepository.Callback<FileTransfer>() {
                @Override
                public void onSuccess(FileTransfer stored) {
                    if (stored != null) acceptStoredIncoming(stored);
                }
                @Override
                public void onError(@NonNull Exception error) {
                    notifyFailure(transferId, "Could not load incoming file offer");
                }
            });
            return;
        }
        acceptStoredIncoming(transfer);
    }

    public void rejectIncoming(@NonNull String transferId) {
        repository.getByTransferId(transferId, new FileTransferRepository.Callback<FileTransfer>() {
            @Override
            public void onSuccess(FileTransfer transfer) {
                if (transfer == null) return;
                FileTransfer updated = copyStatus(transfer, FileTransferStatus.REJECTED, transfer.transferredBytes);
                persistAndNotify(updated);
                ChatNotifications.cancelFileOffer(appContext,
                        transfer.senderPeerId, transfer.transferId);
                sendControl(endpointByPeerId.get(transfer.senderPeerId),
                        FileTransferProtocol.ControlType.FILE_REJECT,
                        metadataFor(updated), "Rejected");
            }
            @Override
            public void onError(@NonNull Exception error) {
                notifyFailure(transferId, "Could not reject incoming file");
            }
        });
    }

    public void cancel(@NonNull String transferId) {
        FileTransfer transfer = transfersById.get(transferId);
        if (transfer == null) return;
        FileTransfer updated = copyStatus(transfer, FileTransferStatus.CANCELLED, transfer.transferredBytes);
        persistAndNotify(updated);
        ChatNotifications.cancelFileOffer(appContext,
                transfer.senderPeerId, transfer.transferId);
        if (payloadIdByTransferId.containsKey(transferId)) {
            Long payloadId = payloadIdByTransferId.get(transferId);
            if (payloadId != null) {
                connectionsClient.cancelPayload(payloadId);
                incomingPayloadsById.remove(payloadId);
                pendingPayloadEndpoints.remove(payloadId);
            }
        }
        String remoteEndpoint = endpointByPeerId.get(transfer.outgoing
                ? transfer.receiverPeerId : transfer.senderPeerId);
        sendControl(remoteEndpoint, FileTransferProtocol.ControlType.FILE_CANCELLED,
                metadataFor(updated), "Cancelled");
    }

    public void onPayloadReceived(@NonNull String endpointId,
                                  @NonNull Payload payload) {
        if (payload.getType() != Payload.Type.FILE) return;
        Long payloadId = payload.getId();
        incomingPayloadsById.put(payloadId, payload);
        String transferId = transferByPayloadId.get(payloadId);
        if (transferId == null) {
            pendingPayloadEndpoints.put(payloadId, endpointId);
            Log.w(TAG, "Received file payload before transfer metadata; mapping it pending");
            return;
        }
        FileTransfer transfer = transfersById.get(transferId);
        if (transfer == null) return;
        String endpoint = endpointByPeerId.get(transfer.senderPeerId);
        if (endpoint == null || !endpoint.equals(endpointId)) {
            incomingPayloadsById.remove(payloadId);
        }
    }

    public void onPayloadTransferUpdate(@NonNull String endpointId,
                                        @NonNull PayloadTransferUpdate update) {
        String transferId = transferByPayloadId.get(update.getPayloadId());
        if (transferId == null) {
            if (update.getStatus() == PayloadTransferUpdate.Status.SUCCESS) {
                pendingSuccessUpdates.put(update.getPayloadId(), update);
            }
            return;
        }
        FileTransfer transfer = transfersById.get(transferId);
        if (transfer == null) return;
        long bytes = update.getBytesTransferred();
        long total = update.getTotalBytes() > 0 ? update.getTotalBytes() : transfer.fileSize;
        int status = update.getStatus();
        if (status == PayloadTransferUpdate.Status.IN_PROGRESS) {
                FileTransfer progress = new FileTransfer(transfer.transferId,
                        transfer.conversationId, transfer.senderPeerId, transfer.receiverPeerId,
                        transfer.fileName, transfer.mimeType, total, bytes,
                        transfer.timestamp, FileTransferStatus.IN_PROGRESS,
                        transfer.outgoing, transfer.localUri, Long.toString(update.getPayloadId()));
                persistAndNotify(progress);
        } else if (status == PayloadTransferUpdate.Status.SUCCESS) {
                if (transfer.outgoing) {
                    FileTransfer completed = new FileTransfer(transfer.transferId,
                            transfer.conversationId, transfer.senderPeerId, transfer.receiverPeerId,
                            transfer.fileName, transfer.mimeType, total, total,
                            transfer.timestamp, FileTransferStatus.COMPLETED,
                            true, transfer.localUri, Long.toString(update.getPayloadId()));
                    persistAndNotify(completed);
                    sendControl(endpointByPeerId.get(transfer.receiverPeerId),
                            FileTransferProtocol.ControlType.FILE_COMPLETED,
                            metadataFor(completed), "Completed");
                } else {
                    receivePayloadSuccess(endpointId, transfer, update.getPayloadId(), total);
                }
        } else if (status == PayloadTransferUpdate.Status.FAILURE) {
                incomingPayloadsById.remove(update.getPayloadId());
                pendingPayloadEndpoints.remove(update.getPayloadId());
                updateFailed(transfer, "Nearby transfer failed");
        } else if (status == PayloadTransferUpdate.Status.CANCELED) {
                incomingPayloadsById.remove(update.getPayloadId());
                pendingPayloadEndpoints.remove(update.getPayloadId());
                FileTransfer canceled = copyStatus(transfer, FileTransferStatus.CANCELLED, bytes);
                persistAndNotify(canceled);
        }
    }

    private void receiveOffer(@NonNull String endpointId,
                              @NonNull FileTransferMetadata metadata,
                              @NonNull String localPeerId) {
        if (!metadata.receiverPeerId.equals(localPeerId)
                || metadata.fileSize < 0
                || metadata.fileSize > FileTransferProtocol.MAX_FILE_SIZE
                || endpointByPeerId.get(metadata.senderPeerId) == null
                || !endpointByPeerId.get(metadata.senderPeerId).equals(endpointId)) {
            return;
        }
        FileTransfer existing = transfersById.get(metadata.transferId);
        if (existing != null) return;
        repository.getByTransferId(metadata.transferId,
                new FileTransferRepository.Callback<FileTransfer>() {
                    @Override
                    public void onSuccess(FileTransfer stored) {
                        if (stored != null) {
                            dispatchTransfer(stored);
                            return;
                        }
                        FileTransfer incoming = new FileTransfer(metadata.transferId,
                                metadata.senderPeerId, metadata.senderPeerId, localPeerId,
                                metadata.fileName, metadata.mimeType, metadata.fileSize, 0,
                                metadata.timestamp, FileTransferStatus.OFFERED,
                                false, null, metadata.payloadId);
                        persistAndNotify(incoming);
                        PeerIdentity sender = peerIdentityManager.getPeerForEndpoint(endpointId);
                        String senderName = sender == null
                                ? "Nearby device" : sender.username;
                        ChatNotifications.showFileOffer(appContext, metadata.senderPeerId,
                                senderName, metadata.fileName, metadata.fileSize,
                                metadata.transferId);
                    }
                    @Override
                    public void onError(@NonNull Exception error) {
                        notifyFailure(metadata.transferId, "Could not persist incoming file offer");
                    }
                });
    }

    private void acceptStoredIncoming(@NonNull FileTransfer transfer) {
        try {
            File staged = storageManager.prepareIncoming(transfer.fileName);
            FileTransfer accepted = new FileTransfer(transfer.transferId, transfer.conversationId,
                    transfer.senderPeerId, transfer.receiverPeerId, transfer.fileName,
                    transfer.mimeType, transfer.fileSize, 0, transfer.timestamp,
                    FileTransferStatus.ACCEPTED, false, Uri.fromFile(staged).toString(),
                    transfer.payloadId);
            persistAndNotify(accepted);
            ChatNotifications.cancelFileOffer(appContext,
                    transfer.senderPeerId, transfer.transferId);
            String endpoint = endpointByPeerId.get(transfer.senderPeerId);
            sendControl(endpoint, FileTransferProtocol.ControlType.FILE_ACCEPT,
                    metadataFor(accepted), "Accepted");
        } catch (IOException | RuntimeException error) {
            updateFailed(transfer, error.getMessage() == null
                    ? "Could not prepare incoming file storage" : error.getMessage());
        }
    }

    private void acceptControl(@NonNull String endpointId,
                               @NonNull FileTransferMetadata metadata) {
        FileTransfer transfer = transfersById.get(metadata.transferId);
        if (transfer == null) {
            repository.getByTransferId(metadata.transferId,
                    new FileTransferRepository.Callback<FileTransfer>() {
                        @Override
                        public void onSuccess(FileTransfer stored) {
                            if (stored != null) sendAcceptedFile(stored);
                        }
                        @Override
                        public void onError(@NonNull Exception error) {
                            notifyFailure(metadata.transferId, "Could not load outgoing transfer");
                        }
                    });
            return;
        }
        sendAcceptedFile(transfer);
    }

    private void sendAcceptedFile(@NonNull FileTransfer transfer) {
        if (!transfer.outgoing) return;
        if (transfer.localUri == null) {
            updateFailed(transfer, "Staged outgoing file is unavailable");
            return;
        }
        Uri stagedUri = Uri.parse(transfer.localUri);
        File staged = new File(stagedUri.getPath());
        if (!staged.isFile()) {
            updateFailed(transfer, "Staged outgoing file is unavailable");
            return;
        }
        String endpoint = endpointByPeerId.get(transfer.receiverPeerId);
        if (endpoint == null) {
            updateFailed(transfer, "Peer is disconnected");
            return;
        }
        Payload payload;
        try {
            payload = Payload.fromFile(staged);
        } catch (java.io.FileNotFoundException error) {
            updateFailed(transfer, "Staged outgoing file is unavailable");
            return;
        }
        payloadIdByTransferId.put(transfer.transferId, payload.getId());
        transferByPayloadId.put(payload.getId(), transfer.transferId);
        FileTransfer queuedBeforeReady = copyStatus(transfer, FileTransferStatus.QUEUED,
                transfer.transferredBytes);
        FileTransfer queued = new FileTransfer(queuedBeforeReady.transferId,
                queuedBeforeReady.conversationId, queuedBeforeReady.senderPeerId,
                queuedBeforeReady.receiverPeerId, queuedBeforeReady.fileName,
                queuedBeforeReady.mimeType, queuedBeforeReady.fileSize,
                queuedBeforeReady.transferredBytes, queuedBeforeReady.timestamp,
                queuedBeforeReady.status, queuedBeforeReady.outgoing,
                queuedBeforeReady.localUri, Long.toString(payload.getId()));
        persistAndNotify(queued);
        sendControl(endpoint,
                FileTransferProtocol.ControlType.FILE_READY,
                metadataFor(queued), "Ready:" + payload.getId());
        connectionsClient.sendPayload(endpoint, payload)
                .addOnFailureListener(error -> updateFailed(queued,
                        "Nearby could not send the file"));
    }

    private void rejectControl(@NonNull FileTransferMetadata metadata) {
        repository.getByTransferId(metadata.transferId,
                new FileTransferRepository.Callback<FileTransfer>() {
                    @Override
                    public void onSuccess(FileTransfer transfer) {
                        if (transfer == null) return;
                        persistAndNotify(copyStatus(transfer,
                                FileTransferStatus.REJECTED, transfer.transferredBytes));
                    }
                    @Override
                    public void onError(@NonNull Exception error) {
                        notifyFailure(metadata.transferId, "Could not update rejected transfer");
                    }
                });
    }

    private void readyControl(@NonNull String endpointId,
                              @NonNull FileTransferMetadata metadata) {
        if (metadata.payloadId == null) return;
        FileTransfer transfer = transfersById.get(metadata.transferId);
        if (transfer == null) {
            repository.getByTransferId(metadata.transferId,
                    new FileTransferRepository.Callback<FileTransfer>() {
                        @Override
                        public void onSuccess(FileTransfer stored) {
                            if (stored != null) readyStoredTransfer(endpointId, metadata, stored);
                        }
                        @Override
                        public void onError(@NonNull Exception error) {
                            notifyFailure(metadata.transferId, "Could not load ready file transfer");
                        }
                    });
            return;
        }
        readyStoredTransfer(endpointId, metadata, transfer);
    }

    private void readyStoredTransfer(@NonNull String endpointId,
                                     @NonNull FileTransferMetadata metadata,
                                     @NonNull FileTransfer transfer) {
        String senderEndpoint = endpointByPeerId.get(transfer.senderPeerId);
        if (senderEndpoint == null || !senderEndpoint.equals(endpointId)
                || !transfer.senderPeerId.equals(metadata.senderPeerId)
                || !transfer.receiverPeerId.equals(metadata.receiverPeerId)) {
            return;
        }
        long payloadId;
        try {
            payloadId = Long.parseLong(metadata.payloadId);
        } catch (RuntimeException error) {
            return;
        }
        payloadIdByTransferId.put(transfer.transferId, payloadId);
        transferByPayloadId.put(payloadId, transfer.transferId);
        String pendingEndpoint = pendingPayloadEndpoints.remove(payloadId);
        if (pendingEndpoint != null && !pendingEndpoint.equals(endpointId)) {
            incomingPayloadsById.remove(payloadId);
            pendingSuccessUpdates.remove(payloadId);
            return;
        }
        FileTransfer updated = new FileTransfer(transfer.transferId, transfer.conversationId,
                transfer.senderPeerId, transfer.receiverPeerId, transfer.fileName,
                transfer.mimeType, transfer.fileSize, transfer.transferredBytes,
                transfer.timestamp, FileTransferStatus.ACCEPTED, transfer.outgoing,
                transfer.localUri, Long.toString(payloadId));
        persistAndNotify(updated);
        PayloadTransferUpdate pendingSuccess = pendingSuccessUpdates.remove(payloadId);
        if (pendingSuccess != null && !updated.outgoing) {
            long total = pendingSuccess.getTotalBytes() > 0
                    ? pendingSuccess.getTotalBytes() : updated.fileSize;
            receivePayloadSuccess(endpointId, updated, payloadId, total);
        }
    }

    private void completeControl(@NonNull FileTransferMetadata metadata) {
        repository.getByTransferId(metadata.transferId,
                new FileTransferRepository.Callback<FileTransfer>() {
                    @Override
                    public void onSuccess(FileTransfer transfer) {
                        if (transfer == null || !transfer.outgoing) return;
                        persistAndNotify(copyStatus(transfer,
                                FileTransferStatus.COMPLETED, transfer.fileSize));
                        ChatNotifications.cancelFileOffer(appContext,
                                transfer.senderPeerId, transfer.transferId);
                    }
                    @Override
                    public void onError(@NonNull Exception error) {
                        notifyFailure(metadata.transferId, "Could not update completed transfer");
                    }
                });
    }

    private void failControl(@NonNull FileTransferMetadata metadata,
                             @NonNull String detail) {
        repository.getByTransferId(metadata.transferId,
                new FileTransferRepository.Callback<FileTransfer>() {
                    @Override
                    public void onSuccess(FileTransfer transfer) {
                        if (transfer == null) return;
                        persistAndNotify(copyStatus(transfer,
                                FileTransferStatus.FAILED, transfer.transferredBytes));
                        ChatNotifications.cancelFileOffer(appContext,
                                transfer.senderPeerId, transfer.transferId);
                        dispatchFailure(metadata.transferId, detail);
                    }
                    @Override
                    public void onError(@NonNull Exception error) {
                        notifyFailure(metadata.transferId, detail);
                    }
                });
    }

    private void cancelControl(@NonNull FileTransferMetadata metadata) {
        repository.getByTransferId(metadata.transferId,
                new FileTransferRepository.Callback<FileTransfer>() {
                    @Override
                    public void onSuccess(FileTransfer transfer) {
                        if (transfer == null) return;
                        persistAndNotify(copyStatus(transfer,
                                FileTransferStatus.CANCELLED, transfer.transferredBytes));
                        ChatNotifications.cancelFileOffer(appContext,
                                transfer.senderPeerId, transfer.transferId);
                    }
                    @Override
                    public void onError(@NonNull Exception error) {
                        notifyFailure(metadata.transferId, "Could not update cancelled transfer");
                    }
                });
    }

    private void receivePayloadSuccess(@NonNull String endpointId,
                                       @NonNull FileTransfer transfer,
                                       long payloadId,
                                       long totalBytes) {
        Payload payload = incomingPayloadsById.remove(payloadId);
        pendingPayloadEndpoints.remove(payloadId);
        String localUri = transfer.localUri;
        if (localUri == null) {
            updateFailed(transfer, "Incoming file destination is unavailable");
            return;
        }
        try {
            File destination = new File(Uri.parse(localUri).getPath());
            if (payload != null && payload.asFile() != null) {
                storageManager.copyIncomingPayload(destination, payload.asFile());
                try {
                    payload.close();
                } catch (RuntimeException ignored) {}
            } else if (!destination.isFile() || destination.length() <= 0) {
                updateFailed(transfer, "Nearby returned no received file");
                return;
            }
            if (!destination.isFile() || destination.length() <= 0
                    || destination.length() != totalBytes) {
                updateFailed(transfer, "Received file size does not match the transfer offer");
                return;
            }
            Uri publicUri = storageManager.exportToDownloads(
                    destination, transfer.fileName, transfer.mimeType);
            if (publicUri == null) {
                Log.w(TAG, "File transfer completed but device Downloads export failed");
            }
            FileTransfer completed = new FileTransfer(transfer.transferId,
                    transfer.conversationId, transfer.senderPeerId, transfer.receiverPeerId,
                    transfer.fileName, transfer.mimeType, totalBytes, totalBytes,
                    transfer.timestamp, FileTransferStatus.COMPLETED, false,
                    Uri.fromFile(destination).toString(), Long.toString(payloadId));
            persistAndNotify(completed);
            ChatNotifications.cancelFileOffer(appContext,
                    transfer.senderPeerId, transfer.transferId);
            String endpoint = endpointByPeerId.get(transfer.senderPeerId);
            sendControl(endpoint, FileTransferProtocol.ControlType.FILE_COMPLETED,
                    metadataFor(completed), "Completed");
        } catch (IOException | RuntimeException error) {
            updateFailed(transfer, error.getMessage() == null
                    ? "Could not save received file" : error.getMessage());
        }
    }

    private void updateFailed(@NonNull FileTransfer transfer,
                              @NonNull String reason) {
        ChatNotifications.cancelFileOffer(appContext,
                transfer.senderPeerId, transfer.transferId);
        persistAndNotify(copyStatus(transfer, FileTransferStatus.FAILED,
                transfer.transferredBytes));
        dispatchFailure(transfer.transferId, reason);
        String endpoint = endpointByPeerId.get(transfer.outgoing
                ? transfer.receiverPeerId : transfer.senderPeerId);
        sendControl(endpoint, FileTransferProtocol.ControlType.FILE_FAILED,
                metadataFor(transfer), reason);
    }

    private void persistAndNotify(@NonNull FileTransfer transfer) {
        transfersById.put(transfer.transferId, transfer);
        repository.upsert(transfer, new FileTransferRepository.Callback<FileTransfer>() {
            @Override
            public void onSuccess(FileTransfer stored) {
                dispatchTransfer(stored);
            }
            @Override
            public void onError(@NonNull Exception error) {
                dispatchFailure(transfer.transferId, "Could not persist file transfer");
            }
        });
    }

    private void dispatchTransfer(@NonNull FileTransfer transfer) {
        transfersById.put(transfer.transferId, transfer);
        for (FileTransferCallback callback : callbacks) {
            if (transfer.status == FileTransferStatus.OFFERED) {
                callback.onIncomingOffer(transfer);
            } else if (transfer.status == FileTransferStatus.COMPLETED) {
                callback.onTransferCompleted(transfer);
            } else {
                callback.onTransferUpdated(transfer);
            }
        }
    }

    private void dispatchFailure(@NonNull String transferId,
                                 @NonNull String reason) {
        for (FileTransferCallback callback : callbacks) callback.onTransferFailed(transferId, reason);
    }

    private void notifyFailure(@NonNull String transferId,
                               @NonNull String reason) {
        dispatchFailure(transferId, reason);
    }

    private void sendControl(@Nullable String endpointId,
                             @NonNull FileTransferProtocol.ControlType type,
                             @NonNull FileTransferMetadata metadata,
                             @NonNull String detail) {
        if (endpointId == null) {
            notifyFailure(metadata.transferId, "Peer is disconnected");
            return;
        }
        try {
            Payload payload = Payload.fromBytes(FileTransferProtocol.encodeControl(type, metadata, detail));
            connectionsClient.sendPayload(endpointId, payload);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not send file control payload", error);
            notifyFailure(metadata.transferId, "Could not send file transfer control message");
        }
    }

    @NonNull
    private FileTransfer copyStatus(@NonNull FileTransfer transfer,
                                    @NonNull FileTransferStatus status,
                                    long transferredBytes) {
        return new FileTransfer(transfer.transferId, transfer.conversationId,
                transfer.senderPeerId, transfer.receiverPeerId, transfer.fileName,
                transfer.mimeType, transfer.fileSize, transferredBytes, transfer.timestamp,
                status, transfer.outgoing, transfer.localUri, transfer.payloadId);
    }

    @NonNull
    private FileTransferMetadata metadataFor(@NonNull FileTransfer transfer) {
        return new FileTransferMetadata(FileTransferProtocol.VERSION,
                transfer.transferId, transfer.conversationId, transfer.senderPeerId,
                transfer.receiverPeerId, transfer.fileName, transfer.mimeType,
                transfer.fileSize, transfer.timestamp, transfer.payloadId);
    }
}
