package com.shortlist.storage;

import java.io.IOException;
import java.io.InputStream;

public interface FileStorage {

    /**
     * Stores file content under a generated random filename with the given extension.
     *
     * @return the opaque storage path/key used to load or delete the file later
     */
    String store(byte[] content, String extension);

    InputStream open(String storedPath) throws IOException;

    void delete(String storedPath) throws IOException;
}
