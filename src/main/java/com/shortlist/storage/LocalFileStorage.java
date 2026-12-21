package com.shortlist.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LocalFileStorage implements FileStorage {

    private final Path rootDir;

    public LocalFileStorage(@Value("${shortlist.storage.dir}") String storageDir) {
        this.rootDir = Path.of(storageDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.rootDir);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not initialize upload directory", ex);
        }
    }

    @Override
    public String store(byte[] content, String extension) {
        String safeExt = sanitizeExtension(extension);
        String filename = UUID.randomUUID() + safeExt;
        Path target = resolveWithinRoot(filename);
        try {
            Files.createDirectories(rootDir);
            Files.write(target, content);
            return filename;
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to store uploaded file", ex);
        }
    }

    @Override
    public InputStream open(String storedPath) throws IOException {
        Path target = resolveWithinRoot(storedPath);
        return Files.newInputStream(target);
    }

    @Override
    public void delete(String storedPath) throws IOException {
        if (storedPath == null || storedPath.isBlank()) {
            return;
        }
        Path target = resolveWithinRoot(storedPath);
        Files.deleteIfExists(target);
    }

    private Path resolveWithinRoot(String storedPath) {
        Path resolved = rootDir.resolve(storedPath).normalize();
        if (!resolved.startsWith(rootDir) || resolved.equals(rootDir)) {
            throw new IllegalArgumentException("Invalid storage path");
        }
        return resolved;
    }

    private static String sanitizeExtension(String extension) {
        if (extension == null || !extension.matches("\\.[a-zA-Z0-9]{1,10}")) {
            throw new IllegalArgumentException("Invalid file extension");
        }
        return extension;
    }
}
