package com.meshdrop.ui.adapter;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.meshdrop.R;
import com.meshdrop.data.model.SharedFile;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public final class SharedFileAdapter extends RecyclerView.Adapter<SharedFileAdapter.ViewHolder> {
    public interface DeleteAction {
        void delete(@NonNull SharedFile file);
    }

    private final List<SharedFile> files = new ArrayList<>();
    private final DeleteAction deleteAction;

    public SharedFileAdapter(@NonNull DeleteAction deleteAction) {
        this.deleteAction = deleteAction;
    }

    public void submit(@NonNull List<SharedFile> values) {
        files.clear();
        files.addAll(values);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_shared_file, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SharedFile file = files.get(position);
        Context context = holder.itemView.getContext();
        holder.name.setText(file.fileName);
        String date = DateFormat.getDateFormat(context).format(new Date(file.timestamp));
        holder.icon.setImageResource(iconFor(file));
        holder.details.setText(Formatter.formatShortFileSize(context, file.fileSize)
                + " • " + (file.outgoing ? "Sent" : "Received") + " • " + date);
        holder.itemView.setOnClickListener(view -> openFile(context, file));
        holder.delete.setOnClickListener(view -> new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.delete)
                .setMessage(R.string.delete_shared_file_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> deleteAction.delete(file))
                .show());
    }

    private void openFile(@NonNull Context context, @NonNull SharedFile file) {
        if (file.localUri == null) {
            android.widget.Toast.makeText(context, R.string.file_unavailable,
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        Uri storedUri = Uri.parse(file.localUri);
        if (!"file".equals(storedUri.getScheme()) || storedUri.getPath() == null) {
            android.widget.Toast.makeText(context, R.string.file_unavailable,
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        File storedFile = new File(storedUri.getPath());
        if (!storedFile.isFile()) {
            android.widget.Toast.makeText(context, R.string.file_unavailable,
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(context,
                context.getPackageName() + ".fileprovider", storedFile);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, file.mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            context.startActivity(intent);
        } catch (RuntimeException error) {
            android.widget.Toast.makeText(context, R.string.no_app_to_open_file,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private int iconFor(@NonNull SharedFile file) {
        if (file.mimeType.startsWith("image/")) return R.drawable.ic_file_image;
        if (file.mimeType.contains("pdf")
                || file.mimeType.startsWith("text/")
                || file.mimeType.contains("document")
                || file.mimeType.contains("word")) return R.drawable.ic_file_document;
        if (file.mimeType.contains("zip")
                || file.mimeType.contains("archive")
                || file.mimeType.contains("rar")
                || file.mimeType.contains("7z")) return R.drawable.ic_file_archive;
        return R.drawable.ic_file_generic;
    }

    @Override
    public int getItemCount() {
        return files.size();
    }

    public static final class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView details;
        final ImageButton delete;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.shared_file_icon);
            name = itemView.findViewById(R.id.shared_file_name);
            details = itemView.findViewById(R.id.shared_file_details);
            delete = itemView.findViewById(R.id.shared_file_delete);
        }
    }
}
