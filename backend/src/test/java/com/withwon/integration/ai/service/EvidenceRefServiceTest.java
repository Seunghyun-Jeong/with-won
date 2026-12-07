package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.review.ReviewRequestInvalidException;
import com.withwon.domain.review.ReviewTargetNotFoundException;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.EvidenceRef;
import com.withwon.integration.ai.dto.EvidenceReference;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadResult;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// 직원이 입력한 근거(서류 버전, chunkId)를 서버가 확인해 저장 모양으로 바꾸는 규칙(EMP-09)
class EvidenceRefServiceTest {

    private static final long INCIDENT = 1L;

    private final EvidenceVersionRepository versions = mock(EvidenceVersionRepository.class);
    private final EvidenceRefService service = new EvidenceRefService(versions);

    @BeforeEach
    void evidence() {
        Incident own = mock(Incident.class);
        when(own.getId()).thenReturn(INCIDENT);
        Incident other = mock(Incident.class);
        when(other.getId()).thenReturn(2L);
        String chunks = ChunkJson.extracted(new ReadResult(List.of(new ReadLine(1, new Bbox(0, 0, 1, 1), "가"),
                new ReadLine(1, new Bbox(0, 0, 1, 1), "나")), "PDF_TEXT", 0));
        EvidenceVersion ownVersion = version(own, 11);
        ownVersion.completeExtraction(chunks, "{}");
        when(versions.findById(11L)).thenReturn(Optional.of(ownVersion));
        when(versions.findById(12L)).thenReturn(Optional.of(version(own, 12)));
        when(versions.findById(21L)).thenReturn(Optional.of(version(other, 21)));
    }

    private static EvidenceVersion version(Incident incident, long id) {
        EvidenceFile file = new EvidenceFile(incident, "EVIDENCE", true, true, "UPLOADED", "CUSTOMER");
        EvidenceVersion version = new EvidenceVersion(file, 1, "k" + id, "a.pdf", "application/pdf", 1L, "s", "UPLOADED", "PENDING");
        ReflectionTestUtils.setField(version, "id", id);
        return version;
    }

    @Test
    void 이_사건_서류의_줄이면_인용문은_null이고_verified는_true다() {
        List<EvidenceRef> refs = service.confirm(INCIDENT, List.of(new EvidenceReference(11L, 2), new EvidenceReference(11L, 1)));

        assertThat(refs).containsExactly(new EvidenceRef(11L, 2, null, null, true), new EvidenceRef(11L, 1, null, null, true));
    }

    @Test
    void 근거가_없으면_빈_목록이다() {
        assertThat(service.confirm(INCIDENT, null)).isEmpty();
        assertThat(service.confirm(INCIDENT, List.of())).isEmpty();
    }

    @Test
    void 다른_사건_서류이거나_없는_서류_버전이면_404다() {
        assertThatThrownBy(() -> service.confirm(INCIDENT, List.of(new EvidenceReference(21L, 1)))).isInstanceOf(ReviewTargetNotFoundException.class);
        assertThatThrownBy(() -> service.confirm(INCIDENT, List.of(new EvidenceReference(99L, 1)))).isInstanceOf(ReviewTargetNotFoundException.class);
    }

    @Test
    void 서류에_없는_chunkId나_아직_추출되지_않은_서류는_400이다() {
        assertThatThrownBy(() -> service.confirm(INCIDENT, List.of(new EvidenceReference(11L, 3)))).isInstanceOf(ReviewRequestInvalidException.class);
        assertThatThrownBy(() -> service.confirm(INCIDENT, List.of(new EvidenceReference(11L, 0)))).isInstanceOf(ReviewRequestInvalidException.class);
        assertThatThrownBy(() -> service.confirm(INCIDENT, List.of(new EvidenceReference(12L, 1)))).isInstanceOf(ReviewRequestInvalidException.class);
    }
}
