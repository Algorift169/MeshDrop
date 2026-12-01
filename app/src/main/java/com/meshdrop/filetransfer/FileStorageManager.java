package com.meshdrop.filetransfer;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.content.ContentValues;
import android.content.ContentUris;
import android.media.MediaScannerConnection;
import android.webkit.MimeTypeMap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.nearby.connection.Payload;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

public final class FileStorageManager {
    private final Context appContext;

    public FileStorageManager(@NonNull Context context) {
        appContext = context.getApplicationContext();
    }

    @NonNull
    public FileInfo inspect(@NonNull Uri uri) {
        String displayName = null;
        String mimeType = appContext.getContentResolver().getType(uri);
        long size = -1;
        try (Cursor cursor = appContext.getContentResolver().query(
                uri, new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0) displayName = cursor.getString(nameIndex);
                if (sizeIndex >= 0) size = cursor.getLong(sizeIndex);
            }
        } catch (RuntimeException ignored) {}
        if (displayName == null || displayName.trim().isEmpty()) {
            displayName = "shared-file";
        }
        displayName = sanitizeFileName(displayName);
        if (mimeType == null || mimeType.trim().isEmpty()) {
            String extension = extensionOf(displayName);
            mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            if (mimeType == null) mimeType = "application/octet-stream";
        }
        if (size < 0) {
            try (InputStream input = appContext.getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException("Could not open selected file");
                long count = 0;
                byte[] buffer = new byte[16_384];
                int read;
                while ((read = input.read(buffer)) != -1) count += read;
                size = count;
            } catch (IOException error) {
                throw new IllegalArgumentException(error.getMessage(), error);
            }
        }
        if (size < 0 || size > FileTransferProtocol.MAX_FILE_SIZE) {
            throw new IllegalArgumentException("File size is not supported");
        }
        return new FileInfo(displayName, mimeType, size, uri);
    }

    @NonNull
    public File importOutgoing(@NonNull Uri sourceUri,
                               @NonNull String displayName) throws IOException {
        File directory = ensureDirectory("outgoing");
        File destination = uniqueFile(directory, sanitizeFileName(displayName));
        try (InputStream input = appContext.getContentResolver().openInputStream(sourceUri);
             OutputStream output = new FileOutputStream(destination)) {
            if (input == null) throw new IOException("Could not open selected file");
            copy(input, output);
        }
        if (destination.length() == 0) {
            destination.delete();
            throw new IOException("Selected file is empty");
        }
        return destination;
    }

    @NonNull
    public File prepareIncoming(@NonNull String displayName) throws IOException {
        return uniqueFile(ensureDirectory("incoming"), sanitizeFileName(displayName));
    }

    @NonNull
    public File completeIncoming(@NonNull File incomingFile,
                                 @NonNull File partialFile) throws IOException {
        if (!partialFile.isFile()) throw new IOException("Nearby did not persist a received file");
        File destination = incomingFile;
        if (destination.exists()) destination = uniqueFile(destination.getParentFile(),
                destination.getName());
        if (!partialFile.renameTo(destination)) {
            try (InputStream input = new FileInputStream(partialFile);
                 OutputStream output = new FileOutputStream(destination)) {
                copy(input, output);
            }
            partialFile.delete();
        }
        return destination;
    }

    @NonNull
    public File copyIncomingPayload(@NonNull File destination,
                                    @NonNull Payload.File payloadFile) throws IOException {
        if (!isManagedFile(destination)) {
            throw new IOException("Incoming file destination is outside managed storage");
        }
        Uri payloadUri = payloadFile.asUri();
        if (payloadUri != null) {
            try (InputStream input = appContext.getContentResolver().openInputStream(payloadUri)) {
                if (input != null) {
                    return writeIncomingStream(destination, input);
                }
            } catch (IOException | SecurityException ignored) {
                // Fall back to Java file or ParcelFileDescriptor if Uri stream cannot be opened.
            }
        }
        File javaFile = payloadFile.asJavaFile();
        if (javaFile != null && javaFile.isFile()) {
            return copyIncomingPayload(destination, javaFile);
        }
        ParcelFileDescriptor pfd = payloadFile.asParcelFileDescriptor();
        if (pfd != null) {
            try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
                return writeIncomingStream(destination, input);
            }
        }
        throw new IOException("Nearby payload file is unavailable");
    }

    @NonNull
    public File copyIncomingPayload(@NonNull File destination,
                                    @NonNull File nearbyPayloadFile) throws IOException {
        if (!nearbyPayloadFile.isFile()) {
            throw new IOException("Nearby payload file is unavailable");
        }
        if (!isManagedFile(destination)) {
            throw new IOException("Incoming file destination is outside managed storage");
        }
        try (InputStream input = new FileInputStream(nearbyPayloadFile)) {
            return writeIncomingStream(destination, input);
        }
    }

    @NonNull
    private File writeIncomingStream(@NonNull File destination,
                                     @NonNull InputStream input) throws IOException {
        try (OutputStream output = new FileOutputStream(destination)) {
            copy(input, output);
        }
        if (destination.length() == 0) {
            destination.delete();
            throw new IOException("Incoming payload is empty");
        }
        return destination;
    }

    @Nullable
    public Uri exportToDownloads(@NonNull File source,
                                 @NonNull String displayName,
                                 @NonNull String mimeType) {
        if (!source.isFile() || source.length() == 0) return null;
        String safeName = sanitizeFileName(displayName);
        String effectiveMime = resolveMimeType(safeName, mimeType);
        ExportTarget target = exportTargetFor(effectiveMime, extensionOf(safeName));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Uri exported = insertToMediaStore(source, safeName, effectiveMime,
                    target.collection, target.relativePath);
            if (exported == null && !MediaStore.Downloads.EXTERNAL_CONTENT_URI.equals(target.collection)) {
                exported = insertToMediaStore(source, safeName, effectiveMime,
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        Environment.DIRECTORY_DOWNLOADS + "/MeshDrop");
            }
            return exported;
        }

        try {
            File baseDir = Environment.getExternalStoragePublicDirectory(target.legacyDirectory);
            File meshDrop = new File(baseDir, "MeshDrop");
            if (!meshDrop.exists() && !meshDrop.mkdirs()) return null;
            File destination = uniqueFile(meshDrop, safeName);
            try (InputStream input = new FileInputStream(source);
                 OutputStream output = new FileOutputStream(destination)) {
                copy(input, output);
            }
            MediaScannerConnection.scanFile(appContext,
                    new String[] {destination.getAbsolutePath()},
                    new String[] {effectiveMime}, null);
            return Uri.fromFile(destination);
        } catch (IOException | RuntimeException error) {
            return null;
        }
    }

    @Nullable
    private Uri insertToMediaStore(@NonNull File source,
                                   @NonNull String safeName,
                                   @NonNull String mimeType,
                                   @NonNull Uri collection,
                                   @NonNull String relativePath) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                uniqueDisplayName(collection, relativePath, safeName));
        values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        final Uri publicUri;
        try {
            publicUri = appContext.getContentResolver().insert(collection, values);
        } catch (RuntimeException error) {
            return null;
        }
        if (publicUri == null) return null;
        try (InputStream input = new FileInputStream(source);
             OutputStream output = appContext.getContentResolver()
                     .openOutputStream(publicUri, "w")) {
            if (output == null) {
                appContext.getContentResolver().delete(publicUri, null, null);
                return null;
            }
            copy(input, output);
            ContentValues published = new ContentValues();
            published.put(MediaStore.MediaColumns.IS_PENDING, 0);
            appContext.getContentResolver().update(publicUri, published, null, null);
            return publicUri;
        } catch (IOException | RuntimeException error) {
            appContext.getContentResolver().delete(publicUri, null, null);
            return null;
        }
    }

    @NonNull
    static String resolveMimeType(@NonNull String fileName, @Nullable String mimeType) {
        String trimmed = mimeType == null ? "" : mimeType.trim();
        if (!trimmed.isEmpty() && !"application/octet-stream".equalsIgnoreCase(trimmed)) {
            return trimmed;
        }
        String inferred = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extensionOf(fileName));
        if (inferred != null && !inferred.trim().isEmpty()) {
            return inferred;
        }
        return trimmed.isEmpty() ? "application/octet-stream" : trimmed;
    }

    @NonNull
    static ExportTarget exportTargetFor(@NonNull String mimeType, @NonNull String extension) {
        String lowerMime = mimeType.toLowerCase(java.util.Locale.ROOT);
        if (lowerMime.startsWith("image/") || isImageExtension(extension)) {
            return new ExportTarget(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    Environment.DIRECTORY_PICTURES + "/MeshDrop",
                    Environment.DIRECTORY_PICTURES);
        }
        if (lowerMime.startsWith("video/") || isVideoExtension(extension)) {
            return new ExportTarget(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    Environment.DIRECTORY_MOVIES + "/MeshDrop",
                    Environment.DIRECTORY_MOVIES);
        }
        if (lowerMime.startsWith("audio/") || isAudioExtension(extension)) {
            return new ExportTarget(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    Environment.DIRECTORY_MUSIC + "/MeshDrop",
                    Environment.DIRECTORY_MUSIC);
        }
        if (isDocumentType(lowerMime, extension)) {
            Uri filesCollection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    : MediaStore.Files.getContentUri("external");
            return new ExportTarget(
                    filesCollection,
                    Environment.DIRECTORY_DOCUMENTS + "/MeshDrop",
                    Environment.DIRECTORY_DOCUMENTS);
        }
        Uri downloadsCollection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Downloads.EXTERNAL_CONTENT_URI
                : MediaStore.Files.getContentUri("external");
        return new ExportTarget(
                downloadsCollection,
                Environment.DIRECTORY_DOWNLOADS + "/MeshDrop",
                Environment.DIRECTORY_DOWNLOADS);
    }

    private static boolean isImageExtension(@NonNull String extension) {
        switch (extension) {
            case "jpg":
            case "jpeg":
            case "png":
            case "gif":
            case "webp":
            case "bmp":
            case "heic":
            case "heif":
                return true;
            default:
                return false;
        }
    }

    private static boolean isVideoExtension(@NonNull String extension) {
        switch (extension) {
            case "mp4":
            case "mkv":
            case "webm":
            case "mov":
            case "avi":
            case "3gp":
                return true;
            default:
                return false;
        }
    }

    private static boolean isAudioExtension(@NonNull String extension) {
        switch (extension) {
            case "mp3":
            case "wav":
            case "ogg":
            case "m4a":
            case "aac":
            case "flac":
            case "opus":
                return true;
            default:
                return false;
        }
    }

    private static boolean isDocumentType(@NonNull String lowerMime, @NonNull String extension) {
        if (lowerMime.startsWith("text/")
                || "application/pdf".equals(lowerMime)
                || "application/msword".equals(lowerMime)
                || "application/rtf".equals(lowerMime)
                || "application/epub+zip".equals(lowerMime)
                || lowerMime.startsWith("application/vnd.ms-")
                || lowerMime.startsWith("application/vnd.openxmlformats-officedocument.")
                || lowerMime.startsWith("application/vnd.oasis.opendocument.")) {
            return true;
        }
        switch (extension) {
            case "pdf":
            case "doc":
            case "docx":
            case "xls":
            case "xlsx":
            case "ppt":
            case "pptx":
            case "txt":
            case "csv":
            case "rtf":
            case "md":
            case "odt":
            case "ods":
            case "odp":
                return true;
            default:
                return false;
        }
    }

    static final class ExportTarget {
        @NonNull final Uri collection;
        @NonNull final String relativePath;
        @NonNull final String legacyDirectory;

        ExportTarget(@NonNull Uri collection,
                     @NonNull String relativePath,
                     @NonNull String legacyDirectory) {
            this.collection = collection;
            this.relativePath = relativePath;
            this.legacyDirectory = legacyDirectory;
        }
    }

    @NonNull
    private String uniqueDisplayName(@NonNull Uri collection,
                                     @NonNull String relativePath,
                                     @NonNull String displayName) {
        String base = stripExtension(displayName);
        String extension = extensionOf(displayName);
        String suffix = extension.isEmpty() ? "" : "." + extension;
        String candidate = displayName;
        int attempt = 1;
        while (downloadNameExists(collection, relativePath, candidate)) {
            candidate = base + " (" + attempt++ + ")" + suffix;
        }
        return candidate;
    }

    private boolean downloadNameExists(@NonNull Uri collection,
                                       @NonNull String relativePath,
                                       @NonNull String displayName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        String normalizedPath = relativePath.endsWith("/") ? relativePath : relativePath + "/";
        try (Cursor cursor = appContext.getContentResolver().query(
                collection,
                new String[] {MediaStore.MediaColumns.DISPLAY_NAME},
                MediaStore.MediaColumns.DISPLAY_NAME + " = ? AND "
                        + MediaStore.MediaColumns.RELATIVE_PATH + " = ?",
                new String[] {displayName, normalizedPath},
                null)) {
            return cursor != null && cursor.moveToFirst();
        } catch (RuntimeException error) {
            return false;
        }
    }

    public boolean deleteManagedFile(@Nullable String localUri) {
        if (localUri == null) return false;
        try {
            Uri uri = Uri.parse(localUri);
            if (!"file".equals(uri.getScheme()) || uri.getPath() == null) return false;
            File file = new File(uri.getPath());
            if (!isManagedFile(file)) return false;
            return file.delete();
        } catch (RuntimeException error) {
            return false;
        }
    }

    @NonNull
    public Uri contentUriFor(@NonNull File file) {
        return Uri.fromFile(file);
    }

    public boolean isManagedFile(@NonNull File file) {
        File root = new File(appContext.getFilesDir(), "transfers").getAbsoluteFile();
        File candidate = file.getAbsoluteFile();
        try {
            return candidate.toPath().startsWith(root.toPath());
        } catch (RuntimeException error) {
            return false;
        }
    }

    @NonNull
    public static String sanitizeFileName(@NonNull String name) {
        String normalized = name.replace('\\', '/').replace('\u0000', '_').trim();
        int separator = normalized.lastIndexOf('/');
        String safe = separator >= 0 ? normalized.substring(separator + 1).trim() : normalized;
        safe = safe.replace('/', '_');
        if (safe.isEmpty() || safe.matches("_+")) safe = "shared-file";
        if (safe.length() > 200) safe = safe.substring(0, 200);
        return safe;
    }

    private File ensureDirectory(@NonNull String section) throws IOException {
        File root = new File(appContext.getFilesDir(), "transfers");
        File directory = new File(root, section);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Could not create transfer storage");
        }
        if (!directory.isDirectory()) throw new IOException("Transfer storage is invalid");
        return directory;
    }

    @NonNull
    private File uniqueFile(@NonNull File directory, @NonNull String displayName) {
        String base = stripExtension(displayName);
        String extension = extensionOf(displayName);
        String suffix = extension.isEmpty() ? "" : "." + extension;
        File candidate = new File(directory, sanitizeFileName(displayName));
        while (candidate.exists()) {
            candidate = new File(directory, sanitizeFileName(base + "-" + UUID.randomUUID() + suffix));
        }
        return candidate;
    }

    @NonNull
    private static String stripExtension(@NonNull String name) {
        int index = name.lastIndexOf('.');
        return index > 0 ? name.substring(0, index) : name;
    }

    @NonNull
    private static String extensionOf(@NonNull String name) {
        int index = name.lastIndexOf('.');
        if (index < 0 || index == name.length() - 1) return "";
        return name.substring(index + 1).toLowerCase(java.util.Locale.ROOT);
    }

    private static void copy(@NonNull InputStream input,
                             @NonNull OutputStream output) throws IOException {
        byte[] buffer = new byte[16_384];
        int read;
        while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
        output.flush();
    }

    public static final class FileInfo {
        @NonNull public final String displayName;
        @NonNull public final String mimeType;
        public final long size;
        @NonNull public final Uri sourceUri;

        public FileInfo(@NonNull String displayName,
                        @NonNull String mimeType,
                        long size,
                        @NonNull Uri sourceUri) {
            this.displayName = displayName;
            this.mimeType = mimeType;
            this.size = size;
            this.sourceUri = sourceUri;
        }
    }
}
