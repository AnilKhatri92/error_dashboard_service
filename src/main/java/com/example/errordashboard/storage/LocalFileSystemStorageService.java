package com.example.errordashboard.storage;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;

import com.example.errordashboard.config.StorageProperties;
import com.example.errordashboard.exception.StorageOperationException;
import org.springframework.stereotype.Service;

@Service
public class LocalFileSystemStorageService implements LogStorageService {

    private final Path root;

    public LocalFileSystemStorageService(StorageProperties properties) {
        this.root = properties.getStorage().getLocal().getBaseDir().toAbsolutePath().normalize();
    }

    @Override
    public StoredFileMeta store(String fileId, String filename, InputStream content, long sizeBytes) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Path directory = root.resolve(Path.of(Integer.toString(today.getYear()),
            String.format("%02d", today.getMonthValue()), String.format("%02d", today.getDayOfMonth()))).normalize();
        String extension = extensionOf(filename);
        Path destination = directory.resolve(fileId + extension).normalize();
        Path temporary = directory.resolve(fileId + ".tmp-" + UUID.randomUUID()).normalize();
        ensureWithinRoot(directory);
        ensureWithinRoot(destination);
        ensureWithinRoot(temporary);

        try {
            Files.createDirectories(directory);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long copied = 0;
            try (InputStream in = new DigestInputStream(new BufferedInputStream(content), digest);
                 OutputStream out = new BufferedOutputStream(Files.newOutputStream(temporary))) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                    copied += count;
                }
            }
            if (copied != sizeBytes) {
                throw new StorageOperationException("Uploaded content size changed while storing the file");
            }
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, destination);
            }
            String key = root.relativize(destination).toString().replace('\\', '/');
            return new StoredFileMeta(key, copied, HexFormat.of().formatHex(digest.digest()));
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new StorageOperationException("Unable to store uploaded log file", ex);
        } finally {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ignored) {
                // Best-effort cleanup; the original storage failure is more useful.
            }
        }
    }

    @Override
    public InputStream openStream(String storageKey) {
        Path file = resolveKey(storageKey);
        try {
            return new BufferedInputStream(Files.newInputStream(file));
        } catch (IOException ex) {
            throw new StorageOperationException("Unable to open stored log file", ex);
        }
    }

    @Override
    public void delete(String storageKey) {
        Path file = resolveKey(storageKey);
        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            throw new StorageOperationException("Unable to delete stored log file", ex);
        }
    }

    @Override
    public boolean exists(String storageKey) {
        return Files.exists(resolveKey(storageKey));
    }

    private Path resolveKey(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("Storage key is required");
        }
        Path path = root.resolve(storageKey).normalize();
        ensureWithinRoot(path);
        return path;
    }

    private void ensureWithinRoot(Path path) {
        if (!path.normalize().startsWith(root)) {
            throw new IllegalArgumentException("Storage path is outside the configured storage directory");
        }
    }

    private String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot >= 0 ? filename.substring(dot).toLowerCase(java.util.Locale.ROOT) : ".log";
    }
}
