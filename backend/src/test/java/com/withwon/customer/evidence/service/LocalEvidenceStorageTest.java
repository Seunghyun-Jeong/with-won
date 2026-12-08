package com.withwon.customer.evidence.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalEvidenceStorageTest {

    private static final byte[] BODY = "증빙 원본".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path root;

    @Test
    void 사건_id_하위_폴더에_저장하고_읽고_지운다() throws Exception {
        var storage = new LocalEvidenceStorage(root.toString());

        var stored = storage.store(34L, new MockMultipartFile("file", "a.pdf", "application/pdf", BODY));

        assertTrue(stored.storageKey().startsWith("incidents/34/"));
        assertTrue(Files.isDirectory(root.resolve("incidents/34")));
        assertEquals(BODY.length, stored.sizeBytes());
        assertEquals(new String(BODY, StandardCharsets.UTF_8),
                new String(storage.load(stored.storageKey()).getInputStream().readAllBytes(), StandardCharsets.UTF_8));

        storage.delete(stored.storageKey());
        assertFalse(storage.load(stored.storageKey()).exists());
    }

    @Test
    void 바이트를_사건_id_하위_폴더에_저장하고_읽는다() throws Exception {
        var storage = new LocalEvidenceStorage(root.toString());

        String key = storage.storeBytes(34L, BODY, "image/png");

        assertTrue(key.startsWith("incidents/34/"));
        assertEquals(new String(BODY, StandardCharsets.UTF_8),
                new String(storage.load(key).getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void 폴더가_없는_예전_UUID_키도_읽고_지운다() throws Exception {
        var storage = new LocalEvidenceStorage(root.toString());
        String legacyKey = "0f3a1c2e-0000-4000-8000-000000000000";
        Files.write(root.resolve(legacyKey), BODY);

        assertTrue(storage.load(legacyKey).exists());
        storage.delete(legacyKey);
        assertFalse(storage.load(legacyKey).exists());
    }
}
