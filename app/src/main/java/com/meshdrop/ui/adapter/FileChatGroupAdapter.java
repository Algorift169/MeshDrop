package com.meshdrop.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.meshdrop.R;
import com.meshdrop.data.model.FileChatGroup;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FileChatGroupAdapter
        extends RecyclerView.Adapter<FileChatGroupAdapter.ViewHolder> {
    public interface DeleteAction extends SharedFileAdapter.DeleteAction {}

    private final List<FileChatGroup> groups = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private final DeleteAction deleteAction;

    public FileChatGroupAdapter(@NonNull DeleteAction deleteAction) {
        this.deleteAction = deleteAction;
    }

    public void submit(@NonNull List<FileChatGroup> values) {
        groups.clear();
        groups.addAll(values);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_file_chat_group, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        FileChatGroup group = groups.get(position);
        holder.name.setText(group.peerName);
        holder.count.setText(group.files.size() == 1
                ? "1 shared file"
                : group.files.size() + " shared files");
        boolean isExpanded = expanded.contains(group.conversationId);
        holder.files.setVisibility(isExpanded ? View.VISIBLE : View.GONE);
        holder.expand.setRotation(isExpanded ? 180f : 0f);
        holder.files.removeAllViews();
        if (group.files.isEmpty()) {
            TextView empty = new TextView(holder.itemView.getContext());
            empty.setText(R.string.no_shared_files_for_conversation);
            empty.setTextColor(holder.itemView.getContext().getColor(R.color.secondary_text));
            empty.setPadding(0, 12, 0, 4);
            holder.files.addView(empty);
        } else {
            SharedFileAdapter adapter = new SharedFileAdapter(deleteAction);
            adapter.submit(group.files);
            for (int index = 0; index < adapter.getItemCount(); index++) {
                View fileView = LayoutInflater.from(holder.itemView.getContext())
                        .inflate(R.layout.item_shared_file, holder.files, false);
                SharedFileAdapter.ViewHolder fileHolder = new SharedFileAdapter.ViewHolder(fileView);
                adapter.onBindViewHolder(fileHolder, index);
                holder.files.addView(fileView);
            }
        }
        holder.header.setOnClickListener(view -> {
            if (expanded.contains(group.conversationId)) expanded.remove(group.conversationId);
            else expanded.add(group.conversationId);
            notifyItemChanged(position);
        });
    }

    @Override
    public int getItemCount() {
        return groups.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final View header;
        final TextView name;
        final TextView count;
        final ImageView expand;
        final LinearLayout files;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            header = itemView.findViewById(R.id.file_group_header);
            name = itemView.findViewById(R.id.file_group_name);
            count = itemView.findViewById(R.id.file_group_count);
            expand = itemView.findViewById(R.id.file_group_expand);
            files = itemView.findViewById(R.id.file_group_files);
        }
    }
}
