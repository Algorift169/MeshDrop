package com.meshdrop.filetransfer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.meshdrop.data.model.FileTransfer;
import com.meshdrop.data.model.FileTransferStatus;

public class FileTransferStateTest {
    @Test
    public void progressIsCappedAndCompletedStateIsHandled() {
        FileTransfer transfer = new FileTransfer("transfer-1", "peer-a", "local",
                "peer-a", "file.bin", "application/octet-stream", 100,
                125, 1700000000000L, FileTransferStatus.IN_PROGRESS,
                true, null, null);
        assertEquals(100, transfer.progressPercent());

        FileTransfer completed = new FileTransfer("transfer-1", "peer-a", "local",
                "peer-a", "file.bin", "application/octet-stream", 100,
                100, 1700000000000L, FileTransferStatus.COMPLETED,
                true, null, null);
        assertEquals(100, completed.progressPercent());
    }
}
