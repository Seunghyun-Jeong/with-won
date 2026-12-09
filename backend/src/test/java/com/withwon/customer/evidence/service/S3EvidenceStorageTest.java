package com.withwon.customer.evidence.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class S3EvidenceStorageTest {

    private static final String BUCKET = "evidence-bucket";
    private static final byte[] BODY = "증빙 원본 내용".getBytes(StandardCharsets.UTF_8);

    private S3Client s3;
    private S3EvidenceStorage storage;

    @BeforeEach
    void setUp() {
        s3 = mock(S3Client.class);
        storage = new S3EvidenceStorage(s3, BUCKET);
    }

    @Test
    void 저장하면_사건번호_폴더_아래_UUID_키로_올리고_해시와_크기를_돌려준다() throws Exception {
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
        byte[][] uploaded = new byte[1][];
        when(s3.putObject(request.capture(), body.capture())).thenAnswer(invocation -> {
            RequestBody requestBody = invocation.getArgument(1);
            uploaded[0] = requestBody.contentStreamProvider().newStream().readAllBytes();
            return null;
        });

        var stored = storage.store(34L, new MockMultipartFile("file", "a.pdf", "application/pdf", BODY));

        assertEquals(BUCKET, request.getValue().bucket());
        assertEquals(stored.storageKey(), request.getValue().key());
        assertTrue(stored.storageKey().matches("incidents/34/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
        assertEquals("application/pdf", request.getValue().contentType());
        assertEquals(BODY.length, body.getValue().optionalContentLength().orElseThrow());
        assertArrayEquals(BODY, uploaded[0]);
        assertEquals(BODY.length, stored.sizeBytes());
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(BODY)), stored.sha256());
    }

    @Test
    void 바이트를_저장하면_같은_키_규칙과_content_type으로_올린다() throws Exception {
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        byte[][] uploaded = new byte[1][];
        when(s3.putObject(request.capture(), any(RequestBody.class))).thenAnswer(invocation -> {
            RequestBody requestBody = invocation.getArgument(1);
            uploaded[0] = requestBody.contentStreamProvider().newStream().readAllBytes();
            return null;
        });

        String key = storage.storeBytes(34L, BODY, "image/png");

        assertTrue(key.matches("incidents/34/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
        assertEquals(key, request.getValue().key());
        assertEquals("image/png", request.getValue().contentType());
        assertArrayEquals(BODY, uploaded[0]);
    }

    @Test
    void 사건_id가_없으면_올리지_않고_예외를_던진다() {
        var file = new MockMultipartFile("file", "a.pdf", "application/pdf", BODY);

        assertThrows(NullPointerException.class, () -> storage.store(null, file));
        org.mockito.Mockito.verifyNoInteractions(s3);
    }

    @Test
    void 있는_키는_exists와_isReadable이_참이고_길이를_돌려준다() throws Exception {
        when(s3.headObject(any(Consumer.class))).thenReturn(HeadObjectResponse.builder().contentLength(5L).build());

        Resource resource = storage.load("past-cases/PC01/a.pdf");

        assertTrue(resource.exists());
        assertTrue(resource.isReadable());
        assertEquals(5L, resource.contentLength());
        assertEquals("a.pdf", resource.getFilename());
        assertEquals("s3://evidence-bucket/past-cases/PC01/a.pdf", resource.getDescription());
    }

    @Test
    void 없는_키는_exists와_isReadable이_거짓이다() {
        when(s3.headObject(any(Consumer.class))).thenThrow(NoSuchKeyException.builder().build());

        Resource resource = storage.load("missing");

        assertFalse(resource.exists());
        assertFalse(resource.isReadable());
    }

    @Test
    void 읽으면_객체_바이트를_스트리밍으로_돌려준다() throws Exception {
        when(s3.getObject(any(Consumer.class))).thenAnswer(invocation -> new ResponseInputStream<>(
                GetObjectResponse.builder().build(), AbortableInputStream.create(new ByteArrayInputStream(BODY))));

        Resource resource = storage.load("key-1");

        assertArrayEquals(BODY, resource.getInputStream().readAllBytes());
        assertArrayEquals(BODY, resource.getContentAsByteArray());
        ArgumentCaptor<Consumer<GetObjectRequest.Builder>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(s3, org.mockito.Mockito.atLeastOnce()).getObject(captor.capture());
        GetObjectRequest.Builder builder = GetObjectRequest.builder();
        captor.getValue().accept(builder);
        assertEquals(BUCKET, builder.build().bucket());
        assertEquals("key-1", builder.build().key());
    }

    @Test
    void 없는_키의_getInputStream은_FileNotFoundException이다() {
        when(s3.getObject(any(Consumer.class))).thenThrow(NoSuchKeyException.builder().build());

        Resource resource = storage.load("missing");

        assertThrows(FileNotFoundException.class, resource::getInputStream);
        assertThrows(IOException.class, resource::getContentAsByteArray);
    }

    @Test
    void 삭제하면_버킷과_키로_deleteObject를_부른다() {
        storage.delete("key-1");

        ArgumentCaptor<Consumer<DeleteObjectRequest.Builder>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(s3).deleteObject(captor.capture());
        DeleteObjectRequest.Builder builder = DeleteObjectRequest.builder();
        captor.getValue().accept(builder);
        assertEquals(BUCKET, builder.build().bucket());
        assertEquals("key-1", builder.build().key());
    }

    @Test
    void 키가_비면_삭제와_읽기는_IllegalArgumentException이다() {
        assertThrows(IllegalArgumentException.class, () -> storage.delete(" "));
        assertThrows(IllegalArgumentException.class, () -> storage.delete(null));
        assertThrows(IllegalArgumentException.class, () -> storage.load(""));
    }

    @Test
    void 버킷이_비면_생성에_실패한다() {
        assertThrows(IllegalStateException.class, () -> new S3EvidenceStorage(s3, ""));
        assertThrows(IllegalStateException.class, () -> new S3EvidenceStorage(s3, null));
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(S3Client.class, () -> mock(S3Client.class))
            .withUserConfiguration(LocalEvidenceStorage.class, S3EvidenceStorage.class);

    @Test
    void 저장소_설정이_없거나_local이면_로컬_저장소를_쓴다() {
        runner.run(context -> {
            assertTrue(context.getBeansOfType(LocalEvidenceStorage.class).size() == 1);
            assertTrue(context.getBeansOfType(S3EvidenceStorage.class).isEmpty());
        });
        runner.withPropertyValues("withwon.evidence.storage=local").run(context -> {
            assertTrue(context.getBeansOfType(LocalEvidenceStorage.class).size() == 1);
            assertTrue(context.getBeansOfType(S3EvidenceStorage.class).isEmpty());
        });
    }

    @Test
    void 저장소_설정이_s3면_S3_저장소를_쓴다() {
        runner.withPropertyValues("withwon.evidence.storage=s3", "withwon.evidence.s3.bucket=b").run(context -> {
            assertTrue(context.getBeansOfType(S3EvidenceStorage.class).size() == 1);
            assertTrue(context.getBeansOfType(LocalEvidenceStorage.class).isEmpty());
        });
    }

    @Test
    void 저장소_설정이_s3인데_버킷이_없으면_기동에_실패한다() {
        runner.withPropertyValues("withwon.evidence.storage=s3").run(context -> assertTrue(context.getStartupFailure() != null));
    }
}
