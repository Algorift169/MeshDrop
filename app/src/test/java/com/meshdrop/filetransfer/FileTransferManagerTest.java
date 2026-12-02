package com.meshdrop.filetransfer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.tasks.Tasks;
import com.meshdrop.data.model.FileChatGroup;
import com.meshdrop.data.model.FileTransfer;
import com.meshdrop.data.model.FileTransferStatus;
import com.meshdrop.database.repository.FileTransferRepository;
import com.meshdrop.database.repository.FileTransferRepositoryImpl;
import com.meshdrop.messaging.PeerIdentityManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FileTransferManagerTest {
    private Context context;
    private FileTransferManager manager;
    private FileTransferRepository repository;
    private File tempSource;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        repository = FileTransferRepositoryImpl.getInstance(context);
        ConnectionsClient stubClient = (ConnectionsClient) Proxy.newProxyInstance(
                ConnectionsClient.class.getClassLoader(),
                new Class<?>[] {ConnectionsClient.class},
                (proxy, method, args) -> {
                    if (method.getReturnType().getName().equals("com.google.android.gms.tasks.Task")) {
                        return Tasks.forResult(null);
                    }
                    return null;
                });
        Map<String, String> endpoints = new HashMap<>();
        endpoints.put("peer-sender", "endpoint-1");
        manager = new FileTransferManager(context, stubClient, endpoints,
                new PeerIdentityManager(context));
    }

    @After
    public void tearDown() {
        if (tempSource != null && tempSource.exists()) {
            tempSource.delete();
        }
    }

    @Test
    public void incomingFileIsCopiedOnSuccessEvenWhenEmptyAtOnPayloadReceived() throws Exception {
        byte[] content = "hello meshdrop file".getBytes(StandardCharsets.UTF_8);
        String transferId = UUID.randomUUID().toString();
        tempSource = new File(context.getCacheDir(), "nearby-temp-receive.bin");
        assertTrue(tempSource.createNewFile());
        Payload incomingPayload = Payload.fromFile(tempSource);
        long payloadId = incomingPayload.getId();
        FileTransferMetadata metadata = new FileTransferMetadata(
                FileTransferProtocol.VERSION,
                transferId,
                "peer-local",
                "peer-sender",
                "peer-local",
                "note.txt",
                "text/plain",
                content.length,
                System.currentTimeMillis(),
                Long.toString(payloadId));

        AtomicReference<FileTransfer> offeredRef = new AtomicReference<>();
        AtomicReference<FileTransfer> completedRef = new AtomicReference<>();
        AtomicReference<String> failedRef = new AtomicReference<>();
        CountDownLatch offerLatch = new CountDownLatch(1);
        CountDownLatch acceptLatch = new CountDownLatch(1);
        CountDownLatch completeLatch = new CountDownLatch(1);

        manager.addCallback(new FileTransferCallback() {
            @Override
            public void onIncomingOffer(@NonNull FileTransfer transfer) {
                offeredRef.set(transfer);
                offerLatch.countDown();
            }

            @Override
            public void onTransferUpdated(@NonNull FileTransfer transfer) {
                if (transfer.status == FileTransferStatus.ACCEPTED) {
                    acceptLatch.countDown();
                }
            }

            @Override
            public void onTransferCompleted(@NonNull FileTransfer transfer) {
                completedRef.set(transfer);
                completeLatch.countDown();
            }

            @Override
            public void onTransferFailed(@NonNull String id, @NonNull String reason) {
                failedRef.set(reason);
                offerLatch.countDown();
                acceptLatch.countDown();
                completeLatch.countDown();
            }
        });

        // 1. Receive offer
        manager.receiveControl("endpoint-1",
                new FileTransferProtocol.DecodedControl(
                        FileTransferProtocol.ControlType.FILE_OFFER, metadata, "Offer"),
                "peer-local");
        awaitLatch(offerLatch);
        assertNull(failedRef.get());
        assertNotNull(offeredRef.get());

        // 2. Accept incoming offer
        manager.acceptIncoming(transferId);
        awaitLatch(acceptLatch);

        // 3. Receive FILE_PAYLOAD before FILE_READY (empty at start, as Nearby does)
        manager.onPayloadReceived("endpoint-1", incomingPayload);
        assertNull("onPayloadReceived must not fail when temp file is initially empty", failedRef.get());

        // 4. Receive FILE_READY after onPayloadReceived
        manager.receiveControl("endpoint-1",
                new FileTransferProtocol.DecodedControl(
                        FileTransferProtocol.ControlType.FILE_READY, metadata, "Ready"),
                "peer-local");
        pumpMainLooper();

        // 5. Premature FILE_COMPLETED from sender must not complete incoming transfer
        manager.receiveControl("endpoint-1",
                new FileTransferProtocol.DecodedControl(
                        FileTransferProtocol.ControlType.FILE_COMPLETED, metadata, "Completed"),
                "peer-local");
        pumpMainLooper();
        assertNull("Sender FILE_COMPLETED must not mark incoming transfer complete prematurely",
                completedRef.get());

        // 6. Nearby finishes writing the payload and reports SUCCESS
        try (FileOutputStream out = new FileOutputStream(tempSource)) {
            out.write(content);
        }
        PayloadTransferUpdate successUpdate = new PayloadTransferUpdate.Builder()
                .setPayloadId(payloadId)
                .setStatus(PayloadTransferUpdate.Status.SUCCESS)
                .setTotalBytes(content.length)
                .setBytesTransferred(content.length)
                .build();
        manager.onPayloadTransferUpdate("endpoint-1", successUpdate);
        awaitLatch(completeLatch);

        assertNull(failedRef.get());
        FileTransfer completed = completedRef.get();
        assertNotNull(completed);
        assertEquals(FileTransferStatus.COMPLETED, completed.status);
        assertNotNull(completed.localUri);
        File saved = new File(Uri.parse(completed.localUri).getPath());
        assertTrue("Saved local file must exist", saved.isFile());
        assertEquals(content.length, saved.length());

        // Verify the received file is recorded in the Files menu groups
        AtomicReference<java.util.List<FileChatGroup>> groupsRef = new AtomicReference<>();
        CountDownLatch groupsLatch = new CountDownLatch(1);
        repository.getFileChatGroups(new FileTransferRepository.Callback<java.util.List<FileChatGroup>>() {
            @Override
            public void onSuccess(java.util.List<FileChatGroup> groups) {
                groupsRef.set(groups);
                groupsLatch.countDown();
            }

            @Override
            public void onError(@NonNull Exception error) {
                groupsLatch.countDown();
            }
        });
        awaitLatch(groupsLatch);
        assertNotNull(groupsRef.get());
        boolean foundInFilesMenu = false;
        for (FileChatGroup group : groupsRef.get()) {
            if ("peer-sender".equals(group.conversationId)) {
                for (com.meshdrop.data.model.SharedFile file : group.files) {
                    if (transferId.equals(file.transferId)) {
                        foundInFilesMenu = true;
                        break;
                    }
                }
            }
        }
        assertTrue("Received file must be recorded in Files menu groups", foundInFilesMenu);

        // Clean up DB and saved file
        CountDownLatch deleteLatch = new CountDownLatch(1);
        repository.delete(transferId, new FileTransferRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {
                deleteLatch.countDown();
            }

            @Override
            public void onError(@NonNull Exception error) {
                deleteLatch.countDown();
            }
        });
        deleteLatch.await(2, TimeUnit.SECONDS);
    }

    private void awaitLatch(@NonNull CountDownLatch latch) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000L;
        while (latch.getCount() > 0 && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper();
            if (latch.getCount() > 0) {
                Thread.sleep(20);
            }
        }
        ShadowLooper.idleMainLooper();
        assertEquals("Timed out waiting for callback", 0, latch.getCount());
    }

    private void pumpMainLooper() throws InterruptedException {
        Thread.sleep(100);
        ShadowLooper.idleMainLooper();
    }
}
