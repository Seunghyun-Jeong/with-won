package com.withwon.domain.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.domain.evidence.MaskedCopyNotReadyException.Reason;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

// 사본이 없을 때 원본으로 대신하지 않고, 이유(읽는 중 / 만들지 못함)를 가려 알리는지 확인한다.
class MaskedEvidenceCopiesTest {

    private final EvidenceStorage storage = mock(EvidenceStorage.class);
    private final MaskedEvidenceCopies copies = new MaskedEvidenceCopies(storage);

    private EvidenceVersion version(String extractionStatus, String maskedKey) {
        var version = mock(EvidenceVersion.class);
        when(version.getExtractionStatus()).thenReturn(extractionStatus);
        when(version.getMaskedStorageKey()).thenReturn(maskedKey);
        when(version.getMaskedMimeType()).thenReturn("image/png");
        when(version.getOriginalName()).thenReturn("id.jpg");
        return version;
    }

    private Reason reasonOf(EvidenceVersion version) {
        var thrown = org.junit.jupiter.api.Assertions.assertThrows(MaskedCopyNotReadyException.class,
                () -> copies.open(version, IllegalStateException::new));
        return thrown.reason();
    }

    @Test
    void 읽기가_아직_안_끝났으면_READING() {
        assertThat(reasonOf(version("PENDING", null))).isEqualTo(Reason.READING);
    }

    @Test
    void 읽기_상태가_비어_있어도_READING() {
        assertThat(reasonOf(version(null, null))).isEqualTo(Reason.READING);
    }

    @Test
    void 읽기에_실패했으면_UNAVAILABLE() {
        assertThat(reasonOf(version("FAILED", null))).isEqualTo(Reason.UNAVAILABLE);
    }

    @Test
    void 읽기는_끝났는데_사본이_없으면_UNAVAILABLE() {
        assertThat(reasonOf(version("DONE", null))).isEqualTo(Reason.UNAVAILABLE);
    }

    @Test
    void 사본이_없으면_저장소를_열지_않는다() {
        reasonOf(version("PENDING", null));

        verify(storage, never()).load(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void 사본이_있으면_사본과_이름_종류_크기를_준다() {
        when(storage.load("masked")).thenReturn(new ByteArrayResource(new byte[40]));

        var copy = copies.open(version("DONE", "masked"), IllegalStateException::new);

        assertThat(copy.mimeType()).isEqualTo("image/png");
        assertThat(copy.fileName()).isEqualTo("masked_id.jpg");
        assertThat(copy.sizeBytes()).isEqualTo(40);
    }

    @Test
    void 사본_키는_있는데_파일이_없으면_넘겨받은_예외를_던진다() {
        when(storage.load("masked")).thenReturn(new ClassPathResource("no/such/file"));

        assertThatThrownBy(() -> copies.open(version("DONE", "masked"), IllegalStateException::new))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 이미지와_PDF만_사본_대상이다() {
        assertThat(MaskedEvidenceCopies.isTarget("image/jpeg")).isTrue();
        assertThat(MaskedEvidenceCopies.isTarget("image/png")).isTrue();
        assertThat(MaskedEvidenceCopies.isTarget("application/pdf")).isTrue();
        assertThat(MaskedEvidenceCopies.isTarget("audio/mpeg")).isFalse();
        assertThat(MaskedEvidenceCopies.isTarget("text/plain")).isFalse();
    }
}
