package com.meshdrop.ui.activity;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.meshdrop.R;

public final class FullScreenProfilePhotoActivity extends AppCompatActivity {
    public static final String EXTRA_PHOTO_URI = "full_profile_photo_uri";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemePreferences.apply(this);
        setContentView(R.layout.activity_full_screen_profile_photo);

        String uriText = getIntent().getStringExtra(EXTRA_PHOTO_URI);
        ImageView photo = findViewById(R.id.full_profile_photo);
        if (uriText != null) {
            photo.setImageURI(Uri.parse(uriText));
        }
        photo.setOnClickListener(view -> finish());
        findViewById(R.id.full_profile_photo_close).setOnClickListener(view -> finish());
    }
}
