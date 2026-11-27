package com.tinyclass.storage;

import org.springframework.core.io.Resource;
import java.io.*;
import java.util.UUID;

public interface StorageAdapter {
    String provider();
    record Written(long size, String checksum) {}
    Written write(StoredFile file, InputStream source, long limit) throws IOException;
    default Written writeUpload(StoredFile file, InputStream source, long limit) throws IOException {
        return write(file, source, limit);
    }
    Resource read(StoredFile file) throws IOException;
    default void delete(UUID connectionId, String storageKey) throws IOException {
        throw new IOException("The adapter does not delete by remote key");
    }
}
