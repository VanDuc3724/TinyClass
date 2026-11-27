package com.tinyclass.storage;

import com.tinyclass.common.api.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

@Component
class GoogleDriveStorageAdapter implements StorageAdapter {
    static final int CHUNK = 4 * 1024 * 1024;
    private static final Logger log = LoggerFactory.getLogger(GoogleDriveStorageAdapter.class);
    private final DriveClient drive;
    private final DriveConnections connections;
    private final JdbcTemplate jdbc;

    GoogleDriveStorageAdapter(DriveClient drive, DriveConnections connections, JdbcTemplate jdbc) {
        this.drive = drive;
        this.connections = connections;
        this.jdbc = jdbc;
    }

    @Override public String provider() { return "GOOGLE_DRIVE"; }

    @Override public Written write(StoredFile file, InputStream source, long limit) throws IOException {
        var credential = connections.credential(file.getStorageConnectionId());
        long total = file.getSizeBytes();
        if (total <= 0 || total > limit) throw new IOException("Invalid Drive file size");
        try {
            String id = drive.generateId(credential.access());
            if (jdbc.update("""
                    UPDATE files SET storage_key=?,updated_at=statement_timestamp()
                    WHERE id=? AND status='UPLOADING' AND storage_key=?
                    """, id, file.getId(), file.getStorageKey()) != 1) throw new IOException("Drive reservation expired");
            URI session = drive.startUpload(credential.access(), credential.folder(), id, file);
            var hash = sha256();
            byte[] buffer = new byte[(int) Math.min(CHUNK, total)];
            long start = 0;
            while (start < total) {
                int count = (int) Math.min(buffer.length, total - start);
                if (source.readNBytes(buffer, 0, count) != count || (start + count == total && source.read() != -1)) {
                    throw new IOException("Drive upload source size changed");
                }
                hash.update(buffer, 0, count);
                sendChunk(credential.access(), session, id, buffer, start, count, total);
                if (jdbc.update("UPDATE files SET updated_at=statement_timestamp() WHERE id=? AND status='UPLOADING'",
                        file.getId()) != 1) throw new IOException("Drive reservation expired");
                start += count;
            }
            return new Written(total, HexFormat.of().formatHex(hash.digest()));
        } catch (DriveClient.Failure failure) {
            if ("storageQuotaExceeded".equals(failure.reason)) {
                throw new ApiException(HttpStatus.CONFLICT, "DRIVE_QUOTA_EXCEEDED", "Google Drive đã hết dung lượng. Giữ bản nháp và giải phóng dung lượng để tải lại.");
            }
            throw failure;
        }
    }

    private void sendChunk(String token, URI session, String id, byte[] buffer, long start, int count, long total) throws IOException {
        long offset = start;
        long end = start + count;
        for (int attempt = 0; attempt < 5; attempt++) {
            DriveClient.UploadProgress progress;
            try {
                progress = offset == end ? drive.uploadStatus(token, session, total)
                        : drive.uploadChunk(token, session, buffer, offset, (int) (offset - start), (int) (end - offset), total);
            } catch (IOException failure) {
                if (failure instanceof DriveClient.Failure remote && remote.status < 500 && remote.status != 429) throw failure;
                if (Thread.currentThread().isInterrupted()) throw failure;
                progress = drive.uploadStatus(token, session, total);
            }
            if (progress.id() != null) {
                if (!id.equals(progress.id()) || progress.offset() != total || end != total) {
                    throw new IOException("Unexpected Drive upload completion");
                }
                return;
            }
            if (progress.offset() < offset || progress.offset() > end) throw new IOException("Unexpected Drive upload offset");
            offset = progress.offset();
            if (offset == end && end < total) return;
        }
        throw new IOException("Drive upload could not complete");
    }

    @Override public Resource read(StoredFile file) throws IOException {
        String id = DriveClient.identifier(file.getStorageKey());
        var credential = connections.credential(file.getStorageConnectionId());
        long size = file.getSizeBytes();
        drive.verifyFile(credential.access(), id, size, file.getChecksum());
        return new AbstractResource() {
            @Override public String getDescription() { return "file " + file.getId(); }
            @Override public long contentLength() { return size; }
            @Override public boolean exists() { return true; }
            @Override public InputStream getInputStream() { return new RangeStream(credential.access(), id, size); }
        };
    }

    @Override public void delete(UUID connectionId, String storageKey) throws IOException {
        // An unallocated reservation has a local placeholder and was never uploaded to Drive.
        if (storageKey.contains("/")) return;
        var credential = connections.credential(connectionId);
        drive.delete(credential.access(), storageKey);
    }

    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler driveFailedUploadScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("drive-failed-upload-");
        return scheduler;
    }

    @Scheduled(fixedDelay = 60_000, scheduler = "driveFailedUploadScheduler")
    void cleanFailedUpload() {
        if (!connections.enabled()) return;
        var candidates = jdbc.query("""
                SELECT f.id,f.storage_connection_id,f.storage_key FROM files f
                JOIN storage_connections c ON c.id=f.storage_connection_id
                WHERE c.provider='GOOGLE_DRIVE' AND c.status='CONNECTED' AND f.status='FAILED'
                    AND f.storage_cleanup_at IS NULL AND f.storage_key NOT LIKE '%/%'
                ORDER BY f.updated_at,f.id LIMIT 1
                """, (row, index) -> new Failed(row.getObject(1, UUID.class), row.getObject(2, UUID.class), row.getString(3)));
        if (candidates.isEmpty()) return;
        var failed = candidates.getFirst();
        try {
            delete(failed.connection(), failed.key());
            jdbc.update("UPDATE files SET storage_cleanup_at=now() WHERE id=? AND status='FAILED'", failed.id());
        } catch (RuntimeException | IOException failure) {
            jdbc.update("UPDATE files SET updated_at=now() WHERE id=? AND status='FAILED'", failed.id());
            log.warn("Drive cleanup for interrupted upload {} will retry", failed.id());
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private record Failed(UUID id, UUID connection, String key) {}

    private final class RangeStream extends InputStream {
        private final String token;
        private final String id;
        private final long size;
        private long position;
        private InputStream current;

        RangeStream(String token, String id, long size) { this.token = token; this.id = id; this.size = size; }

        @Override public int read() throws IOException {
            if (position == size) return -1;
            int value = stream().read();
            if (value < 0) throw new IOException("Incomplete Drive download");
            position++;
            return value;
        }

        @Override public int read(byte[] target, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, target.length);
            if (length == 0) return 0;
            if (position == size) return -1;
            int read = stream().read(target, offset, (int) Math.min(length, size - position));
            if (read < 0) throw new IOException("Incomplete Drive download");
            position += read;
            return read;
        }

        @Override public long skip(long count) throws IOException {
            long skipped = Math.max(0, Math.min(count, size - position));
            if (skipped > 0) {
                close();
                position += skipped;
            }
            return skipped;
        }

        @Override public void close() throws IOException {
            if (current != null) {
                try { current.close(); } finally { current = null; }
            }
        }

        private InputStream stream() throws IOException {
            if (current == null) current = drive.download(token, id, position, size);
            return current;
        }
    }
}
