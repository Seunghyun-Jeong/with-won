package com.withwon.customer.evidence.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalEvidenceStorageTest {

    private static final byte[] BODY = "증빙 원본".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path root;

    @Test
    void 사건번호_하위_폴더에_저장하고_읽고_지운다() throws Exception {
        var storage = new LocalEvidenceStorage(root.toString());

        var stored = storage.store("INC-PC34", new MockMultipartFile("file", "a.pdf", "application/pdf", BODY));

        assertTrue(stored.storageKey().startsWith("INC-PC34/"));
        assertTrue(Files.isDirectory(root.resolve("INC-PC34")));
        assertEquals(BODY.length, stored.sizeBytes());
        assertEquals(new String(BODY, StandardCharsets.UTF_8),
                new String(storage.load(stored.storageKey()).getInputStream().readAllBytes(), StandardCharsets.UTF_8));

        storage.delete(stored.storageKey());
        assertFalse(storage.load(stored.storageKey()).exists());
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

    @Test
    void 안전하지_않은_폴더_값이면_예외를_던진다() {
        var storage = new LocalEvidenceStorage(root.toString());
        var file = new MockMultipartFile("file", "a.pdf", "application/pdf", BODY);

        for (String folder : new String[]{null, "", " ", "../x", "a/b", "INC PC", "INC-PC34/.."}) {
            assertThrows(IllegalArgumentException.class, () -> storage.store(folder, file), String.valueOf(folder));
        }
    }
}
