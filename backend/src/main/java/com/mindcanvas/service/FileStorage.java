package com.mindcanvas.service;

import java.nio.file.Path;

/**
 * Minimal abstraction over local file storage. The database only stores the
 * relative storage key, never an absolute filesystem path.
 */
public interface FileStorage {

    Path writeTemp(byte[] content);

    void commit(Path tempFile, String storageKey);

    byte[] read(String storageKey);

    boolean exists(String storageKey);

    void deleteQuietly(String storageKey);
}
