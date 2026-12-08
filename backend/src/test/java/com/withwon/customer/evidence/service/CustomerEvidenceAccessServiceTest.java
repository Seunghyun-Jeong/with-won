package com.withwon.customer.evidence.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceFileRepository;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.evidence.EvidenceVersionRepository;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 서류를 지우면 원본과 마스킹 사본 파일을 같이 지우는지 확인한다.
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
        service = new CustomerEvidenceAccessService(incidents, files, versions, storage);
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
}
