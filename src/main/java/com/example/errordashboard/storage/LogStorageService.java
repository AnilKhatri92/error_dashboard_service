package com.example.errordashboard.storage;

import java.io.InputStream;

public interface LogStorageService {
    StoredFileMeta store(String fileId, String filename, InputStream content, long sizeBytes);

    InputStream openStream(String storageKey);

    void delete(String storageKey);

    boolean exists(String storageKey);
}
