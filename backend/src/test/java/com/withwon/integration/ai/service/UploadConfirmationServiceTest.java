package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.customer.evidence.controller.EvidenceNotFoundException;
import com.withwon.customer.evidence.controller.UploadConfirmationConflictException;
import com.withwon.customer.incident.controller.DraftUpdateNotAllowedException;
import com.withwon.customer.incident.controller.IncidentNotFoundException;
import com.withwon.domain.ai.AiEvidenceRepository;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.Incident;
import com.withwon.domain.incident.IncidentRepository;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.ConfirmationRequest;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadResult;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

// 서류 내용 확인 저장(피해-27): 요청 검사, edited 계산, 막는 상태. DB 없이 본다. 값은 모두 가상이다.
class UploadConfirmationServiceTest {

    private static final long CUSTOMER = 7L;
    private static final long INCIDENT = 10L;
    private static final long FILE = 55L;
    private static final long VERSION = 101L;

    private IncidentRepository incidents;
    private AiEvidenceRepository evidences;
    private UploadPrecheckQueryService query;
    private UploadConfirmationService service;
    private Incident incident;
    private EvidenceVersion version;
    private PrecheckStatus status = PrecheckStatus.PASSED;
    private final UploadPrecheckReport after = new UploadPrecheckReport(true, false, List.of());

    @BeforeEach
    void setUp() {
        incidents = mock(IncidentRepository.class);
        evidences = mock(AiEvidenceRepository.class);
        query = mock(UploadPrecheckQueryService.class);
        service = new UploadConfirmationService(new DraftEvidenceFinder(incidents, evidences), query);
        incident = mock(Incident.class);
        when(incident.isDraft()).thenReturn(true);
        when(incidents.findByIdAndCustomer_Id(INCIDENT, CUSTOMER)).thenReturn(Optional.of(incident));
        givenVersion("ID_CARD", idCardChunks());
    }

    private static String idCardChunks() {
        return ChunkJson.extracted(new ReadResult(List.of(
                new ReadLine(1, new Bbox(0.17, 0.34, 0.10, 0.05), "김우리"),
                new ReadLine(1, new Bbox(0.17, 0.41, 0.24, 0.05), "900512-2123456"),
                new ReadLine(1, new Bbox(0.15, 0.67, 0.10, 0.03), "2015. 3. 2.")), "PDF_TEXT", 0));
    }

    /** 서류 파일 FILE의 최신 버전을 VERSION으로 두고, 조회 결과는 그 서류에서 읽은 칸과 현재 status로 만든다. */
    private void givenVersion(String documentType, String extractedChunks) {
        EvidenceFile file = mock(EvidenceFile.class);
        when(file.getId()).thenReturn(FILE);
        when(file.getDocumentType()).thenReturn(documentType);
        version = mock(EvidenceVersion.class);
        when(version.getId()).thenReturn(VERSION);
        when(version.getEvidenceFile()).thenReturn(file);
        when(version.getExtractedChunks()).thenReturn(extractedChunks);
        when(evidences.findLatestVersions(INCIDENT)).thenReturn(List.of(version));
        when(query.read(CUSTOMER, INCIDENT)).thenAnswer(call -> {
            if (!DocumentType.ID_CARD.name().equals(documentType)) {
                return after;
            }
            return new UploadPrecheckReport(true, false, List.of(new Item(FILE, VERSION, documentType, status, false, List.of(),
                    List.of(), ConfirmationFields.of(DocumentType.valueOf(documentType), extractedChunks, List.of()), null)));
        });
    }

    private ConfirmationRequest request(Map<String, String> values) {
        return new ConfirmationRequest(VERSION, values);
    }

    private static Map<String, String> values(String... keyValues) {
        Map<String, String> values = new HashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            values.put(keyValues[i], keyValues[i + 1]);
        }
        return values;
    }

    private CustomerConfirmation saved() {
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(version).confirmByCustomer(json.capture());
        return CustomerConfirmation.fromJson(json.getValue());
    }

    @Test
    void 확인한_값과_칸마다_수정_여부를_저장하고_공백만_다른_값은_수정으로_보지_않는다() {
        service.confirm(CUSTOMER, INCIDENT, FILE, request(values("name", " 김 우리 ", "birthDate", "1990-05-13", "issueDate", "")));

        CustomerConfirmation confirmation = saved();
        assertThat(confirmation.confirmedAt()).isNotNull();
        assertThat(confirmation.fields()).containsExactly(
                new CustomerConfirmation.Field("name", "성명", "김 우리", false),
                new CustomerConfirmation.Field("birthDate", "생년월일", "1990-05-13", true),
                // 서류에 있던 값을 비웠다
                new CustomerConfirmation.Field("issueDate", "발급일", null, true));
    }

    @Test
    void 서류를_못_읽어_고객이_채운_칸은_수정으로_보고_비운_선택_칸은_수정이_아니다() {
        givenVersion("ID_CARD", null);

        service.confirm(CUSTOMER, INCIDENT, FILE, request(values("name", "김우리", "birthDate", "1990-05-12")));

        assertThat(saved().fields()).containsExactly(
                new CustomerConfirmation.Field("name", "성명", "김우리", true),
                new CustomerConfirmation.Field("birthDate", "생년월일", "1990-05-12", true),
                new CustomerConfirmation.Field("issueDate", "발급일", null, false));
    }

    @Test
    void 확인_뒤의_조회_결과를_돌려준다() {
        givenVersion("ID_CARD", idCardChunks());
        var report = service.confirm(CUSTOMER, INCIDENT, FILE, request(values("name", "김우리", "birthDate", "1990-05-12")));

        assertThat(report.evidences()).hasSize(1);
    }

    @Test
    void 읽는_중이거나_점검_불가인_서류도_확인을_받는다() {
        for (PrecheckStatus allowed : List.of(PrecheckStatus.CHECKING, PrecheckStatus.UNAVAILABLE, PrecheckStatus.PASSED)) {
            status = allowed;
            givenVersion("ID_CARD", null);

            service.confirm(CUSTOMER, INCIDENT, FILE, request(values("name", "김우리", "birthDate", "1990-05-12")));

            verify(version).confirmByCustomer(anyString());
        }
    }

    @Test
    void 막힌_서류와_동의가_없는_서류는_409로_거절한다() {
        for (PrecheckStatus rejected : List.of(PrecheckStatus.BLOCKED, PrecheckStatus.NOT_CONSENTED)) {
            status = rejected;
            givenVersion("ID_CARD", idCardChunks());

            assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, request(values("name", "김우리", "birthDate", "1990-05-12"))))
                    .isInstanceOfSatisfying(UploadConfirmationConflictException.class,
                            e -> assertThat(e.code()).isEqualTo(UploadConfirmationConflictException.NOT_ALLOWED));
            verify(version, never()).confirmByCustomer(anyString());
        }
    }

    @Test
    void 최신_버전이_아니면_409로_거절한다() {
        assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, new ConfirmationRequest(100L, values("name", "김우리"))))
                .isInstanceOfSatisfying(UploadConfirmationConflictException.class,
                        e -> assertThat(e.code()).isEqualTo(UploadConfirmationConflictException.STALE_VERSION));
        verify(version, never()).confirmByCustomer(anyString());
    }

    @Test
    void 본인_사건이_아니면_찾지_못한_사건으로_거절한다() {
        assertThatThrownBy(() -> service.confirm(99L, INCIDENT, FILE, request(values()))).isInstanceOf(IncidentNotFoundException.class);
        verify(evidences, never()).findLatestVersions(INCIDENT);
    }

    @Test
    void 임시저장이_아닌_사건은_거절한다() {
        when(incident.isDraft()).thenReturn(false);

        assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, request(values("name", "김우리"))))
                .isInstanceOf(DraftUpdateNotAllowedException.class);
        verify(version, never()).confirmByCustomer(anyString());
    }

    @Test
    void 사건에_없는_서류_파일이면_찾지_못한_서류로_거절한다() {
        assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, 999L, request(values()))).isInstanceOf(EvidenceNotFoundException.class);
    }

    @Test
    void 필수_칸이_비었거나_모르는_key면_400으로_거절하고_저장하지_않는다() {
        // 생년월일이 빠짐, 성명이 공백뿐, 모르는 key
        for (Map<String, String> bad : List.of(values("name", "김우리"), values("name", "  ", "birthDate", "1990-05-12"),
                values("name", "김우리", "birthDate", "1990-05-12", "ssn", "900512-2123456"))) {
            assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, request(bad))).isInstanceOf(IllegalArgumentException.class);
        }
        verify(version, never()).confirmByCustomer(anyString());
    }

    @Test
    void 요청_본문이_비면_400이다() {
        assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, new ConfirmationRequest(VERSION, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, new ConfirmationRequest(null, values())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 확인_대상이_아닌_서류와_앱이_만든_신청서_PDF는_400으로_거절한다() {
        givenVersion("EVIDENCE", null);
        assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, request(values()))).isInstanceOf(IllegalArgumentException.class);

        givenVersion("RELIEF_APPLICATION", null);
        when(version.getOriginalName()).thenReturn("피해구제신청서-0123456789abcdef.pdf");
        assertThatThrownBy(() -> service.confirm(CUSTOMER, INCIDENT, FILE, request(values()))).isInstanceOf(IllegalArgumentException.class);
    }
}
