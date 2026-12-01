package com.meshdrop.filetransfer;

import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class FileTransferMetadataTest {
    @Test
    public void validatesRequiredIdentifiersAndNames() {
        assertThrows(IllegalArgumentException.class,
                () -> FileTransferProtocol.validateMetadata(new FileTransferMetadata(
                        FileTransferProtocol.VERSION, "", "peer-a", "peer-a", "peer-b",
                        "file.txt", "text/plain", 10, 1700000000000L, null)));
        assertThrows(IllegalArgumentException.class,
                () -> FileTransferProtocol.validateMetadata(new FileTransferMetadata(
                        FileTransferProtocol.VERSION, "transfer-1", "peer/a", "peer-a", "peer-b",
                        "file.txt", "text/plain", 10, 1700000000000L, null)));
        FileTransferProtocol.validateMetadata(new FileTransferMetadata(
                FileTransferProtocol.VERSION, "transfer-1", "peer-a", "peer-a", "peer-b",
                "../file.txt", "text/plain", 10, 1700000000000L, null));
    }
}
