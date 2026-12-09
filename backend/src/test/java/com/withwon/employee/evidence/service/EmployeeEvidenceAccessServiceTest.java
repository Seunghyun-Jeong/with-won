package com.withwon.employee.evidence.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.customer.evidence.service.EvidenceStorage;
import com.withwon.domain.audit.AuditLog;
import com.withwon.domain.audit.AuditLogRepository;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.evidence.MaskedEvidenceCopies;
import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.domain.evidence.MaskedCopyNotReadyException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;

// 직원이 서류를 열 때 기본은 마스킹 사본이고, 원본은 original=true일 때만 열며 VIEW_ORIGINAL로 남는지 확인한다.
class EmployeeEvidenceAccessServiceTest {

    private final EvidenceFileRepository files = mock(EvidenceFileRepository.class);
    private final EvidenceVersionRepository versions = mock(EvidenceVersionRepository.class);
    private final EvidenceStorage storage = mock(EvidenceStorage.class);
    private final AuditLogRepository audit = mock(AuditLogRepository.class);
    private final EmployeeEvidenceAccessService service =
            new EmployeeEvidenceAccessService(mock(EmployeeIncidentAccessService.class), files, versions, storage, audit,
                    new MaskedEvidenceCopies(storage));
    private EvidenceVersion version;

    @BeforeEach
    void setUp() {
        when(files.findByIdAndIncident_Id(3L, 1L)).thenReturn(Optional.of(mock(EvidenceFile.class)));
        version = mock(EvidenceVersion.class);
        when(version.getId()).thenReturn(5L);
        when(version.getStorageKey()).thenReturn("incidents/1/original");
        when(version.getMimeType()).thenReturn("image/jpeg");
        when(version.getOriginalName()).thenReturn("id.jpg");
        when(version.getSizeBytes()).thenReturn(100L);
        when(versions.findByIdAndEvidenceFile_Id(5L, 3L)).thenReturn(Optional.of(version));
        when(storage.load("incidents/1/original")).thenReturn(new ByteArrayResource(new byte[100]));
    }

    private void withMaskedCopy() {
        when(version.getMaskedStorageKey()).thenReturn("incidents/1/masked");
        when(version.getMaskedMimeType()).thenReturn("image/png");
        when(storage.load("incidents/1/masked")).thenReturn(new ByteArrayResource(new byte[40]));
    }

    private String loggedAction() {
        var captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(audit).save(captor.capture());
        return captor.getValue().getAction();
    }

    @Test
    void 열람_권한자는_마스킹_사본만_열고_원본은_담당자_확인에서_막힌다() {
        withMaskedCopy();
        var access = mock(EmployeeIncidentAccessService.class);
        when(access.getAssignedIncident(9L, 1L)).thenThrow(new com.withwon.domain.incident.IncidentNotAssignedException());
        var viewerService = new EmployeeEvidenceAccessService(access, files, versions, storage, audit,
                new MaskedEvidenceCopies(storage));

        assertThat(viewerService.load(9L, 1L, 3L, 5L, false).mimeType()).isEqualTo("image/png");
        assertThatThrownBy(() -> viewerService.load(9L, 1L, 3L, 5L, true))
                .isInstanceOf(com.withwon.domain.incident.IncidentNotAssignedException.class);
    }

    @Test
    void 기본은_마스킹_사본을_내려주고_VIEW로_남긴다() {
        withMaskedCopy();

        var downloaded = service.load(9L, 1L, 3L, 5L, false);

        assertThat(downloaded.mimeType()).isEqualTo("image/png");
        assertThat(downloaded.fileName()).isEqualTo("masked_id.jpg");
        assertThat(downloaded.sizeBytes()).isEqualTo(40);
        assertThat(loggedAction()).isEqualTo("VIEW");
    }

    @Test
    void original이_true이면_원본을_내려주고_VIEW_ORIGINAL로_남긴다() {
        withMaskedCopy();

        var downloaded = service.load(9L, 1L, 3L, 5L, true);

        assertThat(downloaded.mimeType()).isEqualTo("image/jpeg");
        assertThat(downloaded.fileName()).isEqualTo("id.jpg");
        assertThat(downloaded.sizeBytes()).isEqualTo(100);
        assertThat(loggedAction()).isEqualTo("VIEW_ORIGINAL");
    }

    @Test
    void 마스킹_사본이_없으면_원본으로_넘기지_않고_409이며_기록도_남기지_않는다() {
        assertThatThrownBy(() -> service.load(9L, 1L, 3L, 5L, false)).isInstanceOf(MaskedCopyNotReadyException.class);

        verify(audit, never()).save(any());
        verify(storage, never()).load("incidents/1/original");
    }

    @Test
    void 사본이_없어도_original이_true이면_원본을_연다() {
        var downloaded = service.load(9L, 1L, 3L, 5L, true);

        assertThat(downloaded.fileName()).isEqualTo("id.jpg");
    }
}
