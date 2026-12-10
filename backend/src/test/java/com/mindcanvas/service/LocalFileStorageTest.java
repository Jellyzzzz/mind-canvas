package com.mindcanvas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageTest {

    @TempDir
    Path tempDir;

    private LocalFileStorage storage() {
        LocalFileStorage storage = new LocalFileStorage(tempDir.toString());
        storage.initialize();
        return storage;
    }

    @Test
    void writesReadsAndDeletesByRelativeKey() {
        LocalFileStorage storage = storage();
        byte[] content = "image-bytes".getBytes(StandardCharsets.UTF_8);
        String key = "subject/case/artwork.png";

        Path temp = storage.writeTemp(content);
        storage.commit(temp, key);

        assertThat(storage.exists(key)).isTrue();
        assertThat(storage.read(key)).isEqualTo(content);

        storage.deleteQuietly(key);
        assertThat(storage.exists(key)).isFalse();
    }

    @Test
    void rejectsStorageKeysOutsideTheRoot() {
        LocalFileStorage storage = storage();
        assertThatThrownBy(() -> storage.read("../outside.png"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMissingOrRelativeStorageRoots() {
        for (String root : new String[] {null, "", "  ", "data", "../data"}) {
            assertThatThrownBy(() -> new LocalFileStorage(root))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("绝对路径");
        }
    }
}
