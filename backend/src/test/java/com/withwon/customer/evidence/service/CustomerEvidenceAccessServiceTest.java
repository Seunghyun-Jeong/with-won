package com.withwon.customer.evidence.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.evidence.MaskedCopyNotReadyException;
import com.withwon.domain.evidence.MaskedEvidenceCopies;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

// 서류를 지우면 원본과 마스킹 사본 파일을 같이 지우는지, 미리보기는 사본만 주는지 확인한다.
class CustomerEvidenceAccessServiceTest {

    private final EvidenceFileRepository files = mock(EvidenceFileRepository.class);
    private final EvidenceVersionRepository versions = mock(EvidenceVersionRepository.class);
    private final EvidenceStorage storage = mock(EvidenceStorage.class);
    private CustomerEvidenceAccessService service;

    @BeforeEach
    void setUp() {
        var incidents = mock(IncidentRepository.class);
        var incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidents.findCustomerIncidentForUpdate(10L, 7L)).thenReturn(Optional.of(incident));
        var file = mock(EvidenceFile.class);
        when(files.findByIdAndIncident_IdAndIncident_Customer_Id(55L, 10L, 7L)).thenReturn(Optional.of(file));
        service = new CustomerEvidenceAccessService(incidents, files, versions, storage, new MaskedEvidenceCopies(storage));
    }

    private EvidenceVersion version(String key, String maskedKey) {
        var version = mock(EvidenceVersion.class);
        when(version.getStorageKey()).thenReturn(key);
        when(version.getMaskedStorageKey()).thenReturn(maskedKey);
        return version;
    }

    @Test
    void 서류를_지우면_원본과_마스킹_사본_파일을_지운다() {
        var version = version("incidents/10/original", "incidents/10/masked");
        when(versions.findAllByEvidenceFile_IdAndEvidenceFile_Incident_Customer_IdOrderByVersionNoDesc(55L, 7L))
                .thenReturn(List.of(version));

        service.delete(7L, 10L, 55L);

        verify(storage).delete("incidents/10/original");
        verify(storage).delete("incidents/10/masked");
    }

    @Test
    void 사본이_없는_서류는_원본만_지운다() {
        var version = version("incidents/10/original", null);
        when(versions.findAllByEvidenceFile_IdAndEvidenceFile_Incident_Customer_IdOrderByVersionNoDesc(55L, 7L))
                .thenReturn(List.of(version));

        service.delete(7L, 10L, 55L);

        verify(storage).delete("incidents/10/original");
        verify(storage, never()).delete(null);
    }

    private EvidenceVersion previewVersion(String mimeType, String extractionStatus, String maskedKey) {
        var version = version("incidents/10/original", maskedKey);
        when(version.getMimeType()).thenReturn(mimeType);
        when(version.getOriginalName()).thenReturn("id.jpg");
        when(version.getSizeBytes()).thenReturn(100L);
        when(version.getExtractionStatus()).thenReturn(extractionStatus);
        when(version.getMaskedMimeType()).thenReturn("image/png");
        when(versions.findAllByEvidenceFile_IdAndEvidenceFile_Incident_Customer_IdOrderByVersionNoDesc(55L, 7L))
                .thenReturn(List.of(version));
        when(storage.load("incidents/10/original")).thenReturn(new ByteArrayResource(new byte[100]));
        when(storage.load("incidents/10/masked")).thenReturn(new ByteArrayResource(new byte[40]));
        return version;
    }

    @Test
    void 미리보기는_사본을_주고_원본은_열지_않는다() {
        previewVersion("image/jpeg", "DONE", "incidents/10/masked");

        var preview = service.loadPreview(7L, 10L, 55L);

        assertThat(preview.masked()).isTrue();
        assertThat(preview.mimeType()).isEqualTo("image/png");
        assertThat(preview.fileName()).isEqualTo("masked_id.jpg");
        assertThat(preview.sizeBytes()).isEqualTo(40);
        verify(storage, never()).load("incidents/10/original");
    }

    @Test
    void 사본_대상인데_사본이_없으면_원본으로_넘기지_않고_409() {
        previewVersion("image/jpeg", "PENDING", null);

        assertThatThrownBy(() -> service.loadPreview(7L, 10L, 55L)).isInstanceOf(MaskedCopyNotReadyException.class);

        verify(storage, never()).load("incidents/10/original");
    }

    @Test
    void 사본_대상이_아닌_형식은_원본을_준다() {
        previewVersion("audio/mpeg", "DONE", null);

        var preview = service.loadPreview(7L, 10L, 55L);

        assertThat(preview.masked()).isFalse();
        assertThat(preview.mimeType()).isEqualTo("audio/mpeg");
        assertThat(preview.fileName()).isEqualTo("id.jpg");
        assertThat(preview.sizeBytes()).isEqualTo(100);
    }
}
