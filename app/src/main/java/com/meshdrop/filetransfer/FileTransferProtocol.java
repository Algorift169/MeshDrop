package com.meshdrop.filetransfer;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

public final class FileTransferProtocol {
    public static final int VERSION = 1;
    public static final int MAX_CONTROL_BYTES = 8 * 1024;
    public static final long MAX_FILE_SIZE = 512L * 1024 * 1024;

    public enum ControlType {
        FILE_OFFER,
        FILE_ACCEPT,
        FILE_REJECT,
        FILE_READY,
        FILE_COMPLETED,
        FILE_FAILED,
        FILE_CANCELLED
    }

    private FileTransferProtocol() {}

    @NonNull
    public static byte[] encodeControl(@NonNull ControlType type,
                                       @NonNull FileTransferMetadata metadata,
                                       @NonNull String statusDetail) {
        if (metadata.protocolVersion != VERSION) {
            throw new IllegalArgumentException("Unsupported file protocol version");
        }
        validateMetadata(metadata);
        try {
            JSONObject json = new JSONObject();
            json.put("v", VERSION);
            json.put("type", type.name());
            json.put("transferId", metadata.transferId);
            json.put("conversationId", metadata.conversationId);
            json.put("senderPeerId", metadata.senderPeerId);
            json.put("receiverPeerId", metadata.receiverPeerId);
            json.put("fileName", metadata.fileName);
            json.put("mimeType", metadata.mimeType);
            json.put("fileSize", metadata.fileSize);
            json.put("timestamp", metadata.timestamp);
            json.put("detail", statusDetail);
            if (metadata.payloadId != null) json.put("payloadId", metadata.payloadId);
            byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_CONTROL_BYTES) {
                throw new IllegalArgumentException("File control packet exceeds size limit");
            }
            return bytes;
        } catch (JSONException error) {
            throw new IllegalArgumentException("Could not encode file control packet", error);
        }
    }

    @NonNull
    public static DecodedControl decodeControl(@NonNull byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_CONTROL_BYTES) {
            throw new IllegalArgumentException("Invalid file control packet size");
        }
        try {
            JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            int version = json.getInt("v");
            if (version != VERSION) throw new IllegalArgumentException("Unsupported file protocol version");
            ControlType type;
            try {
                type = ControlType.valueOf(json.getString("type"));
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("Unsupported file control type", error);
            }
            FileTransferMetadata metadata = new FileTransferMetadata(
                    version,
                    json.getString("transferId"),
                    json.getString("conversationId"),
                    json.getString("senderPeerId"),
                    json.getString("receiverPeerId"),
                    json.getString("fileName"),
                    json.optString("mimeType", "application/octet-stream"),
                    json.getLong("fileSize"),
                    json.getLong("timestamp"),
                    json.optString("payloadId", null));
            validateMetadata(metadata);
            return new DecodedControl(type, metadata,
                    json.optString("detail", ""));
        } catch (JSONException error) {
            throw new IllegalArgumentException("Malformed file control packet", error);
        }
    }

    public static void validateMetadata(@NonNull FileTransferMetadata metadata) {
        validateId(metadata.transferId, "transfer ID");
        validateId(metadata.conversationId, "conversation ID");
        validateId(metadata.senderPeerId, "sender peer ID");
        validateId(metadata.receiverPeerId, "receiver peer ID");
        if (metadata.fileName == null || metadata.fileName.trim().isEmpty()
                || metadata.fileName.length() > 255) {
            throw new IllegalArgumentException("Invalid file name");
        }
        if (metadata.mimeType == null || metadata.mimeType.length() > 255) {
            throw new IllegalArgumentException("Invalid MIME type");
        }
        if (metadata.fileSize < 0 || metadata.fileSize > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("Invalid file size");
        }
        if (metadata.timestamp <= 0) throw new IllegalArgumentException("Invalid timestamp");
        if (metadata.payloadId != null) validateId(metadata.payloadId, "payload ID");
    }

    private static void validateId(@NonNull String value, @NonNull String label) {
        if (value.isEmpty() || value.length() > 128) {
            throw new IllegalArgumentException("Invalid " + label);
        }
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (!(Character.isLetterOrDigit(character)
                    || character == '-' || character == '_' || character == '.')) {
                throw new IllegalArgumentException("Invalid " + label);
            }
        }
    }

    public static final class DecodedControl {
        @NonNull public final ControlType type;
        @NonNull public final FileTransferMetadata metadata;
        @NonNull public final String detail;

        public DecodedControl(@NonNull ControlType type,
                              @NonNull FileTransferMetadata metadata,
                              @NonNull String detail) {
            this.type = type;
            this.metadata = metadata;
            this.detail = detail;
        }
    }
}
