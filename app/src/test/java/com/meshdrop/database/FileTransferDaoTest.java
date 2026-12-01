package com.meshdrop.database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.content.Context;

import com.meshdrop.database.dao.ConversationDao;
import com.meshdrop.database.dao.FileTransferDao;
import com.meshdrop.database.entity.ConversationEntity;
import com.meshdrop.database.entity.FileTransferEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FileTransferDaoTest {
    private Context context;
    private String databaseName;
    private MeshDropDatabase database;
    private ConversationDao conversationDao;
    private FileTransferDao transferDao;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        databaseName = "file-transfer-test-" + UUID.randomUUID() + ".db";
        database = new MeshDropDatabase(context, databaseName);
        conversationDao = new ConversationDao(database);
        transferDao = new FileTransferDao(database);
        conversationDao.upsert(new ConversationEntity(
                "peer-a", "peer-a", "Alex", "", "TEXT", 0, 100, 100));
    }

    @After
    public void tearDown() {
        database.close();
        context.deleteDatabase(databaseName);
    }

    @Test
    public void insertsUpdatesProgressAndFiltersCompletedFiles() {
        FileTransferEntity transfer = transfer("transfer-1", "peer-a", "OFFERED", false);
        assertEquals(1, transferDao.insertOrIgnore(transfer));
        assertEquals(1, transferDao.updateStatusAndProgress(
                "transfer-1", "IN_PROGRESS", 512, "payload-1", null));
        assertEquals(512, transferDao.getByTransferId("transfer-1").transferredBytes);

        assertEquals(1, transferDao.updateStatusAndProgress(
                "transfer-1", "COMPLETED", 1024, "payload-1", "file:///tmp/a.pdf"));
        assertEquals(1, transferDao.getCompletedForConversation("peer-a").size());

        transferDao.updateStatusAndProgress("transfer-1", "FAILED", 512, null, null);
        assertEquals(0, transferDao.getCompletedForConversation("peer-a").size());
    }

    @Test
    public void deletionDoesNotTouchOtherConversations() {
        transferDao.insertOrIgnore(transfer("transfer-a", "peer-a", "COMPLETED", false));
        conversationDao.upsert(new ConversationEntity(
                "peer-b", "peer-b", "Sam", "", "TEXT", 0, 100, 100));
        transferDao.insertOrIgnore(transfer("transfer-b", "peer-b", "COMPLETED", true));

        assertEquals(1, transferDao.delete("transfer-a"));
        assertNull(transferDao.getByTransferId("transfer-a"));
        assertNotNull(transferDao.getByTransferId("transfer-b"));
        assertEquals(1, transferDao.getCompletedForConversation("peer-b").size());
    }

    private FileTransferEntity transfer(String id, String peerId,
                                        String status, boolean outgoing) {
        return new FileTransferEntity(id, peerId, outgoing ? "local-user" : peerId,
                outgoing ? peerId : "local-user", "report.pdf", "application/pdf",
                1024, 0, 1700000000000L, status, outgoing, null, null);
    }
}
