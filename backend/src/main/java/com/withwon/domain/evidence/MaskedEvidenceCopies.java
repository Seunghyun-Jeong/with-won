package com.withwon.domain.evidence;

import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.domain.ai.ExtractionStatus;
import com.withwon.domain.evidence.MaskedCopyNotReadyException.Reason;
import com.withwon.integration.ai.service.AiJobService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Supplier;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * 개인정보를 가린 사본을 여는 한 곳. 직원과 고객이 같은 규칙을 쓴다: 사본이 없으면 원본으로 대신하지 않고
 * {@link MaskedCopyNotReadyException}(409)을 던진다.
 */
@Component
public class MaskedEvidenceCopies {

    public record Copy(Resource resource, String mimeType, String fileName, long sizeBytes) {
    }

    private final EvidenceStorage storage;

    public MaskedEvidenceCopies(EvidenceStorage storage) {
        this.storage = storage;
    }

    /** 사본을 만드는 형식인가. 읽기(READ)를 도는 형식과 같다. 녹음이나 txt는 읽지 않으므로 사본도 없다. */
    public static boolean isTarget(String mimeType) {
        return AiJobService.READABLE_MIME_TYPES.contains(mimeType);
    }

    /** 사본 키는 있는데 저장소에 파일이 없으면 호출한 쪽(직원, 고객)의 404 예외를 던진다. */
    public Copy open(EvidenceVersion version, Supplier<? extends RuntimeException> notFound) {
        if (version.getMaskedStorageKey() == null) {
            throw new MaskedCopyNotReadyException(reasonWithoutCopy(version));
        }
        Resource resource = storage.load(version.getMaskedStorageKey());
        if (!resource.exists() || !resource.isReadable()) {
            throw notFound.get();
        }
        try {
            return new Copy(resource, version.getMaskedMimeType(), "masked_" + version.getOriginalName(),
                    resource.contentLength());
        } catch (IOException e) {
            throw new UncheckedIOException("마스킹 사본 크기를 읽지 못함", e);
        }
    }

    // 읽는 중이면 곧 생기고, 읽기가 끝났거나 실패했는데 없으면 앞으로도 없다.
    private static Reason reasonWithoutCopy(EvidenceVersion version) {
        boolean reading = version.getExtractionStatus() == null
                || ExtractionStatus.PENDING.name().equals(version.getExtractionStatus());
        return reading ? Reason.READING : Reason.UNAVAILABLE;
    }
}
