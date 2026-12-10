package com.mindcanvas.service;

import com.mindcanvas.exception.StorageException;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LocalFileStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorage.class);

    private final Path root;
    private final Path tempRoot;

    public LocalFileStorage(@Value("${app.file-storage.root}") String root) {
        if (root == null || root.isBlank()) {
            throw new IllegalArgumentException(
                    "请配置 app.file-storage.root / APP_FILE_STORAGE_ROOT，且必须为绝对路径");
        }
        Path configuredRoot = Path.of(root);
        if (!configuredRoot.isAbsolute()) {
            throw new IllegalArgumentException(
                    "画作存储目录必须为绝对路径，不能依赖启动目录: " + root);
        }
        this.root = configuredRoot.normalize();
        this.tempRoot = this.root.resolve(".tmp");
    }

    @PostConstruct
    void initialize() {
        try {
            Files.createDirectories(root);
            Files.createDirectories(tempRoot);
        } catch (IOException e) {
            throw new StorageException("无法初始化文件存储目录: " + root, e);
        }
        log.info("Local file storage root: {}", root);
    }

    @Override
    public Path writeTemp(byte[] content) {
        Path temp = null;
        try {
            temp = Files.createTempFile(tempRoot, "upload-", ".tmp");
            Files.write(temp, content);
            return temp;
        } catch (IOException e) {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // best effort cleanup
                }
            }
            throw new StorageException("写入临时文件失败", e);
        }
    }

    @Override
    public void commit(Path tempFile, String storageKey) {
        Path target = resolve(storageKey);
        try {
            Files.createDirectories(target.getParent());
            try {
                Files.move(tempFile, target,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new StorageException("保存画作文件失败", e);
        }
    }

    @Override
    public byte[] read(String storageKey) {
        Path file = resolve(storageKey);
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new StorageException("读取画作文件失败: " + storageKey, e);
        }
    }

    @Override
    public boolean exists(String storageKey) {
        try {
            return Files.isRegularFile(resolve(storageKey));
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void deleteQuietly(String storageKey) {
        try {
            Path file = resolve(storageKey);
            if (Files.deleteIfExists(file)) {
                removeEmptyParents(file.getParent());
            }
        } catch (IOException | RuntimeException e) {
            log.warn("清理旧画作文件失败: {}", storageKey, e);
        }
    }

    private void removeEmptyParents(Path directory) {
        Path current = directory;
        while (current != null && current.startsWith(root) && !current.equals(root) && !current.equals(tempRoot)) {
            try (Stream<Path> entries = Files.list(current)) {
                if (entries.findAny().isPresent()) {
                    return;
                }
            } catch (IOException e) {
                return;
            }
            try {
                Files.deleteIfExists(current);
            } catch (IOException e) {
                return;
            }
            current = current.getParent();
        }
    }

    private Path resolve(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("storageKey 不能为空");
        }
        Path resolved = root.resolve(storageKey).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new IllegalArgumentException("storageKey 超出存储根目录: " + storageKey);
        }
        return resolved;
    }
}
