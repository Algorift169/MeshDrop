package com.meshdrop.filetransfer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FileStorageManagerTest {
    @Test
    public void sanitizesTraversalAndUniqueNames() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        FileStorageManager storage = new FileStorageManager(context);

        assertEquals("file.txt", FileStorageManager.sanitizeFileName("../../shared/file.txt"));

        File incoming = new File(context.getFilesDir(), "transfers/incoming");
        incoming.mkdirs();
        File existing = new File(incoming, "unique.txt");
        try (FileOutputStream output = new FileOutputStream(existing)) {
            output.write("existing".getBytes());
        }
        File destination = storage.prepareIncoming("unique.txt");
        assertFalse(destination.equals(existing));
        assertTrue(destination.getName().startsWith("unique-"));
        existing.delete();
        destination.delete();
    }

    @Test
    public void deletesOnlyManagedFiles() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        FileStorageManager storage = new FileStorageManager(context);
        File outside = new File(context.getCacheDir(), "outside.bin");
        assertTrue(outside.createNewFile());

        assertFalse(storage.deleteManagedFile(android.net.Uri.fromFile(outside).toString()));
        assertTrue(outside.exists());
        outside.delete();
    }

    @Test
    public void routesExportsByFileType() {
        FileStorageManager.ExportTarget imageTarget =
                FileStorageManager.exportTargetFor("image/jpeg", "jpg");
        assertEquals(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageTarget.collection);
        assertEquals(Environment.DIRECTORY_PICTURES + "/MeshDrop", imageTarget.relativePath);

        FileStorageManager.ExportTarget videoTarget =
                FileStorageManager.exportTargetFor("video/mp4", "mp4");
        assertEquals(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoTarget.collection);
        assertEquals(Environment.DIRECTORY_MOVIES + "/MeshDrop", videoTarget.relativePath);

        FileStorageManager.ExportTarget audioTarget =
                FileStorageManager.exportTargetFor("audio/mpeg", "mp3");
        assertEquals(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, audioTarget.collection);
        assertEquals(Environment.DIRECTORY_MUSIC + "/MeshDrop", audioTarget.relativePath);

        FileStorageManager.ExportTarget docTarget =
                FileStorageManager.exportTargetFor("application/pdf", "pdf");
        assertEquals(Environment.DIRECTORY_DOCUMENTS + "/MeshDrop", docTarget.relativePath);

        FileStorageManager.ExportTarget archiveTarget =
                FileStorageManager.exportTargetFor("application/zip", "zip");
        assertEquals(Environment.DIRECTORY_DOWNLOADS + "/MeshDrop", archiveTarget.relativePath);
    }

    @Test
    public void resolvesMimeTypeFromExtensionWhenGeneric() {
        Shadows.shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("png", "image/png");
        Shadows.shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("pdf", "application/pdf");

        assertEquals("image/png",
                FileStorageManager.resolveMimeType("photo.png", "application/octet-stream"));
        assertEquals("application/pdf",
                FileStorageManager.resolveMimeType("report.pdf", ""));
        assertEquals("text/plain",
                FileStorageManager.resolveMimeType("notes.txt", "text/plain"));
        assertEquals(Environment.DIRECTORY_PICTURES + "/MeshDrop",
                FileStorageManager.exportTargetFor("application/octet-stream", "png").relativePath);
    }
}
