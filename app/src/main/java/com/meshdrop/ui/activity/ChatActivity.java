package com.meshdrop.ui.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.meshdrop.R;
import com.meshdrop.data.model.Message;
import com.meshdrop.data.model.PeerIdentity;
import com.meshdrop.database.repository.ChatRepository;
import com.meshdrop.database.repository.ChatRepositoryImpl;
import com.meshdrop.messaging.MessageDeliveryStatus;
import com.meshdrop.messaging.ChatNotifications;
import com.meshdrop.messaging.PeerAvatarStore;
import com.meshdrop.messaging.MessagingCallback;
import com.meshdrop.messaging.NearbyChatManager;
import com.meshdrop.ui.adapter.MessageAdapter;
import com.meshdrop.ui.adapter.FileTransferAdapter;
import com.meshdrop.data.model.FileTransfer;
import com.meshdrop.data.model.FileTransferStatus;
import com.meshdrop.filetransfer.FileStorageManager;
import com.meshdrop.filetransfer.FileTransferCallback;
import com.meshdrop.database.repository.FileTransferRepository;
import com.meshdrop.database.repository.FileTransferRepositoryImpl;

import java.util.List;

public final class ChatActivity extends AppCompatActivity implements MessagingCallback {
    public static final String EXTRA_PEER_USER_ID = "peer_user_id";
    public static final String EXTRA_PEER_USERNAME = "peer_username";

    private String peerUserId;
    private String peerUsername;
    private NearbyChatManager chatManager;
    private ChatRepository repository;
    private MessageAdapter messageAdapter;
    private RecyclerView messageList;
    private EditText messageInput;
    private TextView connectionStatus;
    private TextView peerAvatar;
    private ImageView peerAvatarPhoto;
    private Uri selectedFileUri;
    private FileStorageManager.FileInfo selectedFileInfo;
    private FileTransferAdapter fileTransferAdapter;
    private FileTransferRepository fileTransferRepository;
    private final ActivityResultLauncher<String[]> filePicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onFileSelected);

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        peerUserId = getIntent().getStringExtra(EXTRA_PEER_USER_ID);
        peerUsername = getIntent().getStringExtra(EXTRA_PEER_USERNAME);
        if (peerUserId == null || peerUserId.trim().isEmpty()) {
            finish();
            return;
        }
        if (peerUsername == null || peerUsername.trim().isEmpty()) {
            peerUsername = getString(R.string.chat_unknown_peer);
        }

        setContentView(R.layout.activity_chat);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        View chatRoot = findViewById(R.id.chat_root);
        chatRoot.setFitsSystemWindows(true);
        chatRoot.addOnLayoutChangeListener((view, left, top, right, bottom,
                                           oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom != oldBottom) scrollToLatest();
        });
        chatManager = NearbyChatManager.getInstance(getApplicationContext());
        repository = ChatRepositoryImpl.getInstance(getApplicationContext());
        fileTransferRepository = FileTransferRepositoryImpl.getInstance(getApplicationContext());

        TextView peerName = findViewById(R.id.chat_peer_name);
        connectionStatus = findViewById(R.id.chat_connection_status);
        peerAvatar = findViewById(R.id.chat_peer_avatar);
        peerAvatarPhoto = findViewById(R.id.chat_peer_avatar_photo);
        peerName.setText(peerUsername);
        findViewById(R.id.chat_peer_avatar_container).setOnClickListener(view ->
                openPeerProfile());
        peerAvatar.setText(initialFor(peerUsername));
        updatePeerAvatar();
        connectionStatus.setText(chatManager.isConnected(peerUserId)
                ? R.string.chat_status_connected
                : R.string.chat_status_disconnected);

        messageList = findViewById(R.id.message_list);
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        messageList.setLayoutManager(layoutManager);
        messageAdapter = new MessageAdapter();
        messageList.setAdapter(messageAdapter);

        messageInput = findViewById(R.id.chat_message_input);
        ImageButton back = findViewById(R.id.chat_back);
        back.setOnClickListener(view -> finish());
        findViewById(R.id.chat_send_button).setOnClickListener(view -> sendMessage());
        findViewById(R.id.chat_attach_button).setOnClickListener(view -> {
            if (!chatManager.isConnected(peerUserId)) {
                Toast.makeText(this, R.string.file_transfer_no_active_peer,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            filePicker.launch(new String[] {"*/*"});
        });
        findViewById(R.id.selected_file_cancel).setOnClickListener(view -> clearFilePreview());
        findViewById(R.id.selected_file_send).setOnClickListener(view -> confirmFileSend());

        RecyclerView transferList = findViewById(R.id.file_transfer_list);
        transferList.setLayoutManager(new LinearLayoutManager(this));
        fileTransferAdapter = new FileTransferAdapter(new FileTransferAdapter.Actions() {
            @Override
            public void accept(@NonNull FileTransfer transfer) {
                chatManager.acceptIncomingFile(transfer.transferId);
            }

            @Override
            public void reject(@NonNull FileTransfer transfer) {
                chatManager.rejectIncomingFile(transfer.transferId);
            }

            @Override
            public void cancel(@NonNull FileTransfer transfer) {
                chatManager.cancelFileTransfer(transfer.transferId);
            }

            @Override
            public void retry(@NonNull FileTransfer transfer) {
                if (selectedFileUri != null) {
                    confirmFileSend();
                } else {
                    Toast.makeText(ChatActivity.this, R.string.file_transfer_failed,
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        transferList.setAdapter(fileTransferAdapter);
        messageInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                findViewById(R.id.chat_send_button).setEnabled(value.toString().trim().length() > 0);
            }

            @Override
            public void afterTextChanged(Editable value) {}
        });
        messageInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage();
                return true;
            }
            return false;
        });
        loadHistory();
        loadFileTransfers();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (chatManager == null || peerUserId == null) return;
        chatManager.addCallback(this);
        chatManager.addFileTransferCallback(fileTransferCallback);
        chatManager.setActiveConversation(peerUserId);
        updatePeerAvatar();
        ChatNotifications.cancel(this, peerUserId);
        repository.markConversationRead(peerUserId, new ChatRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {}

            @Override
            public void onError(@NonNull Exception error) {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(ChatActivity.this, R.string.chat_storage_error,
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        chatManager.retryPendingForPeer(peerUserId);
    }

    @Override
    protected void onStop() {
        if (chatManager != null) {
            chatManager.clearActiveConversation(peerUserId);
            chatManager.removeCallback(this);
            chatManager.removeFileTransferCallback(fileTransferCallback);
        }
        super.onStop();
    }

    private void onFileSelected(@Nullable Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException | UnsupportedOperationException ignored) {}
        try {
            selectedFileUri = uri;
            selectedFileInfo = new FileStorageManager(getApplicationContext()).inspect(uri);
            findViewById(R.id.file_selection_preview).setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.selected_file_name)).setText(selectedFileInfo.displayName);
            ((TextView) findViewById(R.id.selected_file_size)).setText(
                    android.text.format.Formatter.formatShortFileSize(this, selectedFileInfo.size)
                            + " • " + selectedFileInfo.mimeType);
        } catch (RuntimeException error) {
            clearFilePreview();
            Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void clearFilePreview() {
        selectedFileUri = null;
        selectedFileInfo = null;
        findViewById(R.id.file_selection_preview).setVisibility(View.GONE);
    }

    private void confirmFileSend() {
        if (selectedFileUri == null || selectedFileInfo == null) return;
        if (!chatManager.isConnected(peerUserId)) {
            Toast.makeText(this, R.string.file_transfer_no_active_peer,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Uri sendUri = selectedFileUri;
        String displayNameHint = selectedFileInfo == null
                ? null : selectedFileInfo.displayName;
        clearFilePreview();
        chatManager.startFileTransfer(peerUserId, sendUri, displayNameHint);
    }

    private void loadFileTransfers() {
        fileTransferRepository.getForConversation(peerUserId,
                new FileTransferRepository.Callback<List<FileTransfer>>() {
                    @Override
                    public void onSuccess(List<FileTransfer> transfers) {
                        if (isFinishing() || isDestroyed()) return;
                        boolean hasActiveTransfer = false;
                        for (FileTransfer transfer : transfers) {
                            if (isActiveTransfer(transfer)) {
                                fileTransferAdapter.addOrUpdate(transfer);
                                hasActiveTransfer = true;
                            }
                        }
                        findViewById(R.id.file_transfer_list).setVisibility(
                                hasActiveTransfer ? View.VISIBLE : View.GONE);
                    }

                    @Override
                    public void onError(@NonNull Exception error) {
                        Toast.makeText(ChatActivity.this, R.string.chat_storage_error,
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private final FileTransferCallback fileTransferCallback = new FileTransferCallback() {
        @Override
        public void onIncomingOffer(@NonNull FileTransfer transfer) {
            if (peerUserId.equals(transfer.conversationId)) {
                fileTransferAdapter.addOrUpdate(transfer);
                findViewById(R.id.file_transfer_list).setVisibility(View.VISIBLE);
            }
        }

        @Override
        public void onTransferUpdated(@NonNull FileTransfer transfer) {
            if (peerUserId.equals(transfer.conversationId)) {
                if (isActiveTransfer(transfer)) {
                    fileTransferAdapter.addOrUpdate(transfer);
                    findViewById(R.id.file_transfer_list).setVisibility(View.VISIBLE);
                } else {
                    boolean remaining = fileTransferAdapter.remove(transfer.transferId);
                    findViewById(R.id.file_transfer_list).setVisibility(
                            remaining ? View.VISIBLE : View.GONE);
                }
            }
        }

        @Override
        public void onTransferCompleted(@NonNull FileTransfer transfer) {
            if (peerUserId.equals(transfer.conversationId)) {
                boolean remaining = fileTransferAdapter.remove(transfer.transferId);
                findViewById(R.id.file_transfer_list).setVisibility(
                        remaining ? View.VISIBLE : View.GONE);
                if (!transfer.outgoing) {
                    Toast.makeText(ChatActivity.this, R.string.file_saved_to_downloads,
                            Toast.LENGTH_LONG).show();
                }
            }
        }

        @Override
        public void onTransferFailed(@NonNull String transferId,
                                     @NonNull String reason) {
            Toast.makeText(ChatActivity.this, reason, Toast.LENGTH_LONG).show();
        }
    };

    private boolean isActiveTransfer(@NonNull FileTransfer transfer) {
        return transfer.status == com.meshdrop.data.model.FileTransferStatus.OFFERED
                || transfer.status == com.meshdrop.data.model.FileTransferStatus.WAITING_FOR_ACCEPTANCE
                || transfer.status == com.meshdrop.data.model.FileTransferStatus.ACCEPTED
                || transfer.status == com.meshdrop.data.model.FileTransferStatus.QUEUED
                || transfer.status == com.meshdrop.data.model.FileTransferStatus.IN_PROGRESS
                || transfer.status == com.meshdrop.data.model.FileTransferStatus.FAILED;
    }

    private void sendMessage() {
        String body = messageInput.getText().toString().trim();
        if (body.isEmpty()) return;
        findViewById(R.id.chat_send_button).setEnabled(false);
        chatManager.sendText(peerUserId, body, new ChatRepository.Callback<Message>() {
            @Override
            public void onSuccess(Message message) {
                if (isFinishing() || isDestroyed()) return;
                messageInput.setText("");
                messageAdapter.addOrUpdate(message);
                scrollToLatest();
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (isFinishing() || isDestroyed()) return;
                findViewById(R.id.chat_send_button).setEnabled(true);
                Toast.makeText(ChatActivity.this, R.string.message_send_error,
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadHistory() {
        repository.getMessages(peerUserId, new ChatRepository.Callback<List<Message>>() {
            @Override
            public void onSuccess(List<Message> messages) {
                if (isFinishing() || isDestroyed()) return;
                messageAdapter.mergeHistory(messages);
                updateEmptyState();
                scrollToLatest();
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(ChatActivity.this, R.string.chat_storage_error,
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    @Override
    public void onConnectionEstablished(@NonNull PeerIdentity peer) {
        if (!peer.userId.equals(peerUserId)) return;
        updatePeerName(peer.username);
        connectionStatus.setText(R.string.chat_status_connected);
    }

    @Override
    public void onPeerIdentityReceived(@NonNull String endpointId,
                                       @NonNull PeerIdentity peer) {
        if (!peer.userId.equals(peerUserId)) return;
        updatePeerName(peer.username);
        connectionStatus.setText(R.string.chat_status_connected);
    }

    @Override
    public void onPeerAvatarUpdated(@NonNull String updatedPeerUserId) {
        if (peerUserId.equals(updatedPeerUserId)) {
            updatePeerAvatar();
        }
    }

    private void updatePeerName(@NonNull String username) {
        peerUsername = username;
        ((TextView) findViewById(R.id.chat_peer_name)).setText(peerUsername);
        peerAvatar.setText(initialFor(peerUsername));
        updatePeerAvatar();
    }

    private void openPeerProfile() {
        Intent intent = new Intent(this, PeerProfileActivity.class);
        intent.putExtra(PeerProfileActivity.EXTRA_PEER_USER_ID, peerUserId);
        intent.putExtra(PeerProfileActivity.EXTRA_PEER_USERNAME, peerUsername);
        startActivity(intent);
    }

    private void updatePeerAvatar() {
        android.net.Uri avatarUri = PeerAvatarStore.getPeerAvatarUri(this, peerUserId);
        if (avatarUri == null) {
            peerAvatarPhoto.setVisibility(android.view.View.GONE);
            peerAvatar.setVisibility(android.view.View.VISIBLE);
        } else {
            peerAvatarPhoto.setImageURI(null);
            peerAvatarPhoto.setImageURI(avatarUri);
            peerAvatarPhoto.setVisibility(android.view.View.VISIBLE);
            peerAvatar.setVisibility(android.view.View.GONE);
        }
    }

    @Override
    public void onConnectionDisconnected(@NonNull String disconnectedPeerUserId) {
        if (peerUserId.equals(disconnectedPeerUserId)) {
            connectionStatus.setText(R.string.chat_status_disconnected);
        }
    }

    @Override
    public void onMessagePersisted(@NonNull Message message) {
        if (peerUserId.equals(message.conversationId)) {
            messageAdapter.addOrUpdate(message);
            updateEmptyState();
            scrollToLatest();
        }
    }

    @Override
    public void onMessageSent(@NonNull Message message) {
        if (peerUserId.equals(message.conversationId)) {
            messageAdapter.updateDeliveryStatus(message.messageId,
                    MessageDeliveryStatus.SENT.name());
        }
    }

    @Override
    public void onMessageDelivered(@NonNull String messageId) {
        messageAdapter.updateDeliveryStatus(messageId, MessageDeliveryStatus.DELIVERED.name());
    }

    @Override
    public void onMessageReceived(@NonNull Message message) {
        if (peerUserId.equals(message.conversationId)) {
            messageAdapter.addOrUpdate(message);
            updateEmptyState();
            scrollToLatest();
        }
    }

    @Override
    public void onMessageFailed(@NonNull String messageId, @NonNull String reason) {
        messageAdapter.updateDeliveryStatus(messageId, MessageDeliveryStatus.FAILED.name());
    }

    @Override
    public void onMessagingError(@NonNull String message, @Nullable Throwable cause) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void scrollToLatest() {
        int lastPosition = messageAdapter.getItemCount() - 1;
        if (lastPosition >= 0) {
            messageList.post(() -> messageList.scrollToPosition(lastPosition));
        }
    }

    private void updateEmptyState() {
        findViewById(R.id.message_empty_state).setVisibility(
                messageAdapter.getItemCount() == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    @NonNull
    private String initialFor(@NonNull String username) {
        String value = username.trim();
        return value.isEmpty() ? "?" : value.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }
}
