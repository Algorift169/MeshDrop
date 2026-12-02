package com.meshdrop.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.meshdrop.R;
import com.meshdrop.data.model.FileTransfer;
import com.meshdrop.data.model.FileTransferStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FileTransferAdapter
        extends ListAdapter<FileTransfer, FileTransferAdapter.ViewHolder> {
    public interface Actions {
        void accept(@NonNull FileTransfer transfer);
        void reject(@NonNull FileTransfer transfer);
        void cancel(@NonNull FileTransfer transfer);
        void retry(@NonNull FileTransfer transfer);
    }

    private final Actions actions;

    public FileTransferAdapter(@NonNull Actions actions) {
        super(new DiffUtil.ItemCallback<FileTransfer>() {
            @Override
            public boolean areItemsTheSame(@NonNull FileTransfer oldItem,
                                           @NonNull FileTransfer newItem) {
                return oldItem.transferId.equals(newItem.transferId);
            }

            @Override
            public boolean areContentsTheSame(@NonNull FileTransfer oldItem,
                                              @NonNull FileTransfer newItem) {
                return oldItem.status == newItem.status
                        && oldItem.transferredBytes == newItem.transferredBytes;
            }
        });
        this.actions = actions;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_file_transfer, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        FileTransfer transfer = getItem(position);
        holder.name.setText(transfer.fileName);
        holder.status.setText(statusText(holder.itemView, transfer));
        boolean active = transfer.status == FileTransferStatus.IN_PROGRESS;
        holder.progress.setVisibility(active ? View.VISIBLE : View.GONE);
        holder.progress.setProgress(transfer.progressPercent());

        holder.primary.setVisibility(View.GONE);
        holder.secondary.setVisibility(View.GONE);
        if (transfer.status == FileTransferStatus.OFFERED && !transfer.outgoing) {
            holder.primary.setVisibility(View.VISIBLE);
            holder.secondary.setVisibility(View.VISIBLE);
            holder.primary.setText(R.string.accept);
            holder.secondary.setText(R.string.reject);
            holder.primary.setOnClickListener(view -> actions.accept(transfer));
            holder.secondary.setOnClickListener(view -> actions.reject(transfer));
        } else if (transfer.status == FileTransferStatus.WAITING_FOR_ACCEPTANCE
                || transfer.status == FileTransferStatus.QUEUED
                || transfer.status == FileTransferStatus.IN_PROGRESS) {
            holder.secondary.setVisibility(View.VISIBLE);
            holder.secondary.setText(R.string.cancel);
            holder.secondary.setOnClickListener(view -> actions.cancel(transfer));
        } else if (transfer.status == FileTransferStatus.FAILED) {
            holder.primary.setVisibility(View.VISIBLE);
            holder.primary.setText(R.string.retry);
            holder.primary.setOnClickListener(view -> actions.retry(transfer));
        }
    }

    public void addOrUpdate(@NonNull FileTransfer transfer) {
        List<FileTransfer> values = new ArrayList<>(getCurrentList());
        int existing = -1;
        for (int index = 0; index < values.size(); index++) {
            if (values.get(index).transferId.equals(transfer.transferId)) {
                existing = index;
                break;
            }
        }
        if (existing >= 0) values.set(existing, transfer);
        else values.add(transfer);
        Collections.sort(values, (left, right) -> Long.compare(right.timestamp, left.timestamp));
        submitList(values);
    }

    public boolean remove(@NonNull String transferId) {
        List<FileTransfer> values = new ArrayList<>(getCurrentList());
        boolean removed = false;
        for (int index = values.size() - 1; index >= 0; index--) {
            if (values.get(index).transferId.equals(transferId)) {
                values.remove(index);
                removed = true;
            }
        }
        if (removed) {
            submitList(values);
        }
        return !values.isEmpty();
    }

    @NonNull
    private String statusText(@NonNull View view, @NonNull FileTransfer transfer) {
        String size = android.text.format.Formatter.formatShortFileSize(
                view.getContext(), transfer.fileSize);
        switch (transfer.status) {
            case OFFERED:
            case WAITING_FOR_ACCEPTANCE:
                return view.getContext().getString(R.string.file_transfer_waiting) + " • " + size;
            case IN_PROGRESS:
                return view.getContext().getString(R.string.file_transfer_in_progress)
                        + " • " + transfer.progressPercent() + "%";
            case COMPLETED:
                return view.getContext().getString(R.string.file_transfer_completed) + " • " + size;
            case FAILED:
                return view.getContext().getString(R.string.file_transfer_failed);
            case REJECTED:
                return view.getContext().getString(R.string.file_transfer_rejected);
            case CANCELLED:
                return view.getContext().getString(R.string.file_transfer_cancelled);
            default:
                return transfer.status.name();
        }
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView status;
        final ProgressBar progress;
        final MaterialButton primary;
        final MaterialButton secondary;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.file_transfer_name);
            status = itemView.findViewById(R.id.file_transfer_status);
            progress = itemView.findViewById(R.id.file_transfer_progress);
            primary = itemView.findViewById(R.id.file_transfer_primary);
            secondary = itemView.findViewById(R.id.file_transfer_secondary);
        }
    }
}
