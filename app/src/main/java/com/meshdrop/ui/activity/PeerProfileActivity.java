package com.meshdrop.ui.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.meshdrop.R;
import com.meshdrop.data.model.PeerProfile;
import com.meshdrop.messaging.PeerAvatarStore;
import com.meshdrop.messaging.PeerProfileStore;
import com.meshdrop.messaging.MessagingCallback;
import com.meshdrop.messaging.NearbyChatManager;
import com.meshdrop.data.model.Message;
import com.meshdrop.data.model.PeerIdentity;

public final class PeerProfileActivity extends AppCompatActivity implements MessagingCallback {
    public static final String EXTRA_PEER_USER_ID = "peer_profile_user_id";
    public static final String EXTRA_PEER_USERNAME = "peer_profile_username";

    private String peerUserId;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemePreferences.apply(this);
        setContentView(R.layout.activity_peer_profile);

        peerUserId = getIntent().getStringExtra(EXTRA_PEER_USER_ID);
        String username = getIntent().getStringExtra(EXTRA_PEER_USERNAME);
        if (peerUserId == null || peerUserId.trim().isEmpty()) {
            finish();
            return;
        }
        if (username == null || username.trim().isEmpty()) {
            username = getString(R.string.chat_unknown_peer);
        }

        PeerProfile profile = PeerProfileStore.get(this, peerUserId);
        if (profile != null) {
            username = profile.username;
        }

        TextView name = findViewById(R.id.peer_profile_name);
        TextView bio = findViewById(R.id.peer_profile_bio);
        TextView phone = findViewById(R.id.peer_profile_phone);
        TextView initials = findViewById(R.id.peer_profile_initials);
        ImageView photo = findViewById(R.id.peer_profile_photo);

        name.setText(username);
        initials.setText(initialFor(username));
        bio.setText(profile != null && profile.bio != null
                ? profile.bio : getString(R.string.profile_not_set));
        phone.setText(profile != null && profile.phoneNumber != null
                ? profile.phoneNumber : getString(R.string.profile_not_set));

        Uri avatarUri = PeerAvatarStore.getPeerAvatarUri(this, peerUserId);
        if (avatarUri != null) {
            photo.setImageURI(null);
            photo.setImageURI(avatarUri);
            photo.setVisibility(View.VISIBLE);
            initials.setVisibility(View.GONE);
        } else {
            photo.setVisibility(View.GONE);
            initials.setVisibility(View.VISIBLE);
        }

        ImageButton back = findViewById(R.id.peer_profile_back);
        back.setOnClickListener(view -> finish());
        View photoTarget = avatarUri == null
                ? findViewById(R.id.peer_profile_avatar_initials_container)
                : photo;
        photoTarget.setOnClickListener(view -> {
            Uri fullUri = PeerAvatarStore.getPeerAvatarUri(this, peerUserId);
            if (fullUri == null) {
                android.widget.Toast.makeText(this, R.string.profile_photo_unavailable,
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(this, FullScreenProfilePhotoActivity.class);
            intent.putExtra(FullScreenProfilePhotoActivity.EXTRA_PHOTO_URI,
                    fullUri.toString());
            startActivity(intent);
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        NearbyChatManager.getInstance(getApplicationContext()).addCallback(this);
    }

    @Override
    protected void onStop() {
        NearbyChatManager.getInstance(getApplicationContext()).removeCallback(this);
        super.onStop();
    }

    @Override
    public void onPeerProfileUpdated(@NonNull String updatedPeerUserId) {
        if (peerUserId != null && peerUserId.equals(updatedPeerUserId)) {
            recreate();
        }
    }

    @NonNull
    private String initialFor(@NonNull String username) {
        String value = username.trim();
        return value.isEmpty() ? "?" : value.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }
}
