package com.meshdrop.ui.fragment;

import android.os.Bundle;
import android.view.View;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.meshdrop.R;
import com.meshdrop.data.model.FileChatGroup;
import com.meshdrop.data.model.FileTransfer;
import com.meshdrop.data.model.SharedFile;
import com.meshdrop.database.repository.FileTransferRepository;
import com.meshdrop.database.repository.FileTransferRepositoryImpl;
import com.meshdrop.filetransfer.FileTransferCallback;
import com.meshdrop.messaging.NearbyChatManager;
import com.meshdrop.ui.adapter.FileChatGroupAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class FilesFragment extends Fragment {
    private FileTransferRepository repository;
    private NearbyChatManager chatManager;
    private FileChatGroupAdapter adapter;
    private RecyclerView groupsList;
    private TextView emptyTitle;
    private TextView emptyDescription;

    private final FileTransferCallback fileTransferCallback = new FileTransferCallback() {
        @Override
        public void onIncomingOffer(@NonNull FileTransfer transfer) {}

        @Override
        public void onTransferUpdated(@NonNull FileTransfer transfer) {}

        @Override
        public void onTransferCompleted(@NonNull FileTransfer transfer) {
            if (isAdded()) {
                loadGroups();
            }
        }

        @Override
        public void onTransferFailed(@NonNull String transferId, @NonNull String reason) {}
    };

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_files, container, false);
        repository = FileTransferRepositoryImpl.getInstance(requireContext());
        chatManager = NearbyChatManager.getInstance(requireContext().getApplicationContext());
        groupsList = view.findViewById(R.id.file_chat_groups);
        emptyTitle = view.findViewById(R.id.files_empty_title);
        emptyDescription = view.findViewById(R.id.files_empty_description);
        adapter = new FileChatGroupAdapter(file -> deleteFile(file));
        groupsList.setLayoutManager(new LinearLayoutManager(requireContext()));
        groupsList.setAdapter(adapter);
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        if (chatManager != null) {
            chatManager.addFileTransferCallback(fileTransferCallback);
        }
    }

    @Override
    public void onStop() {
        if (chatManager != null) {
            chatManager.removeFileTransferCallback(fileTransferCallback);
        }
        super.onStop();
    }

    @Override
    public void onResume() {
        super.onResume();
        loadGroups();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            loadGroups();
        }
    }

    private void loadGroups() {
        repository.getFileChatGroups(new FileTransferRepository.Callback<List<FileChatGroup>>() {
            @Override
            public void onSuccess(List<FileChatGroup> groups) {
                if (!isAdded()) return;
                boolean empty = groups.isEmpty();
                groupsList.setVisibility(empty ? View.GONE : View.VISIBLE);
                emptyTitle.setVisibility(empty ? View.VISIBLE : View.GONE);
                emptyDescription.setVisibility(empty ? View.VISIBLE : View.GONE);
                adapter.submit(groups);
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), R.string.chat_storage_error,
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void deleteFile(@NonNull SharedFile file) {
        repository.delete(file.transferId, new FileTransferRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {
                loadGroups();
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (isAdded()) {
                    Toast.makeText(requireContext(), R.string.file_unavailable,
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
    }
}
