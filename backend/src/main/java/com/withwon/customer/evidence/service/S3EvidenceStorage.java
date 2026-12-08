package com.withwon.customer.evidence.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
@ConditionalOnProperty(name = "withwon.evidence.storage", havingValue = "s3")
public class S3EvidenceStorage implements EvidenceStorage {

    private final S3Client s3;
    private final String bucket;

    // 리전과 자격 증명은 SDK 기본 chain(AWS_REGION, Pod Identity)이 읽는다.
    public S3EvidenceStorage(S3Client s3, @Value("${withwon.evidence.s3.bucket:}") String bucket) {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("withwon.evidence.s3.bucket must be set when storage is s3.");
        }
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Override
    public StoredEvidence store(Long incidentId, MultipartFile file) {
        String storageKey = EvidenceStorage.newStorageKey(incidentId);
        try (InputStream input = file.getInputStream()) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            DigestInputStream digestInput = new DigestInputStream(input, digest);
            PutObjectRequest.Builder request = PutObjectRequest.builder().bucket(bucket).key(storageKey);
            if (file.getContentType() != null) {
                request.contentType(file.getContentType());
            }
            // 올리는 도중에 해시를 같이 구하므로 통째로 메모리에 올리지 않는다.
            s3.putObject(request.build(), RequestBody.fromInputStream(digestInput, file.getSize()));
            return new StoredEvidence(storageKey, HexFormat.of().formatHex(digest.digest()), file.getSize());
        } catch (IOException e) {
            throw new IllegalStateException("Could not store evidence file.", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    @Override
    public String storeBytes(Long incidentId, byte[] content, String contentType) {
        String storageKey = EvidenceStorage.newStorageKey(incidentId);
        s3.putObject(PutObjectRequest.builder().bucket(bucket).key(storageKey).contentType(contentType).build(),
                RequestBody.fromBytes(content));
        return storageKey;
    }

    @Override
    public Resource load(String storageKey) {
        return new S3Resource(requireKey(storageKey));
    }

    @Override
    public void delete(String storageKey) {
        String key = requireKey(storageKey);
        s3.deleteObject(b -> b.bucket(bucket).key(key));
    }

    private static String requireKey(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("storageKey must not be blank.");
        }
        return storageKey;
    }

    private class S3Resource extends AbstractResource {

        private final String key;

        S3Resource(String key) {
            this.key = key;
        }

        @Override
        public boolean exists() {
            try {
                head();
                return true;
            } catch (NoSuchKeyException e) {
                return false;
            }
        }

        @Override
        public long contentLength() throws IOException {
            try {
                return head().contentLength();
            } catch (NoSuchKeyException e) {
                throw new FileNotFoundException(getDescription() + " does not exist.");
            }
        }

        @Override
        public InputStream getInputStream() throws IOException {
            try {
                return s3.getObject(b -> b.bucket(bucket).key(key));
            } catch (NoSuchKeyException e) {
                throw new FileNotFoundException(getDescription() + " does not exist.");
            }
        }

        @Override
        public String getFilename() {
            return key.substring(key.lastIndexOf('/') + 1);
        }

        @Override
        public String getDescription() {
            return "s3://" + bucket + "/" + key;
        }

        private HeadObjectResponse head() {
            return s3.headObject(b -> b.bucket(bucket).key(key));
        }
    }
}
