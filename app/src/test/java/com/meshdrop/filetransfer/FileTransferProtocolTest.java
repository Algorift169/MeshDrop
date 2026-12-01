package com.meshdrop.filetransfer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class FileTransferProtocolTest {
    private FileTransferMetadata validMetadata() {
        return new FileTransferMetadata(FileTransferProtocol.VERSION,
                "transfer-1", "peer-a", "peer-a", "peer-b",
                "report.pdf", "application/pdf", 2048, 1700000000000L, null);
    }

    @Test
    public void offerRoundTrips() {
        byte[] encoded = FileTransferProtocol.encodeControl(
                FileTransferProtocol.ControlType.FILE_OFFER, validMetadata(), "Offer");
        FileTransferProtocol.DecodedControl decoded = FileTransferProtocol.decodeControl(encoded);
        assertEquals(FileTransferProtocol.ControlType.FILE_OFFER, decoded.type);
        assertEquals("transfer-1", decoded.metadata.transferId);
        assertEquals("report.pdf", decoded.metadata.fileName);
    }

    @Test
    public void acceptsAndRejectsControlTypes() {
        assertEquals(FileTransferProtocol.ControlType.FILE_ACCEPT,
                FileTransferProtocol.decodeControl(FileTransferProtocol.encodeControl(
                        FileTransferProtocol.ControlType.FILE_ACCEPT, validMetadata(), "Accepted")).type);
        assertEquals(FileTransferProtocol.ControlType.FILE_REJECT,
                FileTransferProtocol.decodeControl(FileTransferProtocol.encodeControl(
                        FileTransferProtocol.ControlType.FILE_REJECT, validMetadata(), "Rejected")).type);
    }

    @Test
    public void rejectsMalformedUnsupportedAndInvalidMetadata() {
        assertThrows(IllegalArgumentException.class,
                () -> FileTransferProtocol.decodeControl("not json".getBytes()));
        FileTransferMetadata unsupported = new FileTransferMetadata(99,
                "transfer-1", "peer-a", "peer-a", "peer-b",
                "report.pdf", "application/pdf", 2048, 1700000000000L, null);
        assertThrows(IllegalArgumentException.class,
                () -> FileTransferProtocol.encodeControl(
                        FileTransferProtocol.ControlType.FILE_OFFER, unsupported, "Offer"));
        FileTransferMetadata invalidSize = new FileTransferMetadata(FileTransferProtocol.VERSION,
                "transfer-1", "peer-a", "peer-a", "peer-b",
                "report.pdf", "application/pdf", -1, 1700000000000L, null);
        assertThrows(IllegalArgumentException.class,
                () -> FileTransferProtocol.encodeControl(
                        FileTransferProtocol.ControlType.FILE_OFFER, invalidSize, "Offer"));
    }
}
