# Direct Offline File Transfers

## Overview

MeshDrop sends files directly between established Nearby Connections peers. The sender stages a selected provider URI, sends a metadata offer, waits for recipient acceptance, and then sends the actual Nearby file payload.

## Architecture

- `NearbyChatManager` owns the existing Nearby Connections client and routes control/file payloads to `FileTransferManager`.
- `FileTransferManager` persists records, correlates transfer and payload IDs, tracks progress, and handles accept/reject/cancel/completion/failure.
- `FileStorageManager` stages outgoing URIs and writes received files under app-private `transfers/outgoing` or `transfers/incoming` directories.
- `FileTransferRepositoryImpl` stores transfer metadata and exposes completed shared-file groups.
- `ChatActivity` shows file preview and transfer cards.
- `FilesFragment` displays expandable conversation groups with completed files.

## Transfer flow

1. Select a file from the chat attachment button.
2. Review its display name and size, then confirm or cancel.
3. The app stages the file and persists a `WAITING_FOR_ACCEPTANCE` transfer.
4. The receiver validates stable peer IDs and transfer metadata and chooses Accept or Reject.
5. After acceptance, the sender creates `Payload.fromFile(...)`, announces the payload ID with `FILE_READY`, and sends the file.
6. Nearby `PayloadTransferUpdate` updates persisted progress. Completion requires a successful Nearby transfer plus successful local file persistence.

Control types are `FILE_OFFER`, `FILE_ACCEPT`, `FILE_REJECT`, `FILE_READY`, `FILE_COMPLETED`, `FILE_FAILED`, and `FILE_CANCELLED`.

## Storage and safety

Remote names are sanitized and path components are removed. Unique filenames prevent overwrites. Incoming files are copied into `Downloads/MeshDrop` when Android permits public Downloads storage, and a private app copy remains for in-app history and opening. Android 10+ uses MediaStore without broad storage permission. Android 9 and below may request legacy external write permission for the public fallback. App-private files are also exposed through `FileProvider` for the `transfers/` path.

## States

Supported states are `OFFERED`, `WAITING_FOR_ACCEPTANCE`, `ACCEPTED`, `QUEUED`, `IN_PROGRESS`, `COMPLETED`, `FAILED`, `REJECTED`, and `CANCELLED`. Failed, rejected, and cancelled transfers are excluded from the Files completed-file list.

## Testing

Use two physical Android devices with internet disabled:

1. Connect from one device's Mesh radar.
2. Open the direct chat and attach a PDF.
3. Confirm the preview and send offer.
4. Accept or reject on the receiving device.
5. Verify progress and successful persistence after acceptance.
6. Open Files and verify the file appears under the correct conversation.
7. Open and delete completed files through the UI.
8. Repeat with images and larger files; test disconnect and cancellation behavior.

## Implementation

- Transfer manager: `app/src/main/java/com/meshdrop/filetransfer/`
- Database: `app/src/main/java/com/meshdrop/database/dao/FileTransferDao.java`
- Chat UI: `app/src/main/java/com/meshdrop/ui/activity/ChatActivity.java`
- Files UI: `app/src/main/java/com/meshdrop/ui/fragment/FilesFragment.java`
