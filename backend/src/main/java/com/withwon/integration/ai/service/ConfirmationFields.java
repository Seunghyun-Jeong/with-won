package com.withwon.integration.ai.service;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.integration.ai.dto.ConfirmationField;
import com.withwon.integration.ai.dto.Found;
import com.withwon.integration.ai.dto.PoliceReportFields;
import com.withwon.integration.ai.dto.PoliceReportFields.PoliceTransfer;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReliefFormFields;
import com.withwon.integration.ai.dto.ReliefFormFields.ReliefFormTransfer;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * 고객이 확인하고 고치는 서류 칸의 주인. 서류 종류별 칸 목록(key, label, 필수 여부)과 OCR 줄에서 값을 계산하는 규칙이 여기 한 곳에 있다.
 * 값은 판정 결과에 저장하지 않고 부를 때마다 extracted_chunks 줄로 FormFieldExtractor를 돌려 계산한다(정규식이라 싸다).
 *
 * <p>이체는 "이체 1 금액"처럼 이체마다 펼친 칸이다(key는 transfer1Amount). 신청서는 이체를 하나도 못 읽어도 첫 이체의 칸을 비워서 보여 준다.
 * 이체 금액을 못 읽은 채로 넘어가지 못하게 하려는 것이다. 확인원은 이체를 못 읽으면 이체 칸이 없다. 필수 칸은 서류를 못 읽으면 고객이 직접 채운다.
 * 신분증은 주민번호 뒷자리를 칸에 담지 않는다. 금액은 쉼표 없는 숫자, 날짜는 yyyy-MM-dd, 시각은 yyyy-MM-dd HH:mm이다.
 */
public final class ConfirmationFields {

    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private ConfirmationFields() {
    }

    /** extractedChunks는 evidence_versions.extracted_chunks이고, 아직 읽지 못한 서류(null)는 줄이 없는 것으로 본다. */
    public static List<ConfirmationField> of(DocumentType type, String extractedChunks) {
        return of(type, extractedChunks == null ? List.of() : ChunkJson.extractedLines(extractedChunks));
    }

    static List<ConfirmationField> of(DocumentType type, List<ReadLine> lines) {
        return switch (type) {
            case ID_CARD -> idCard(lines);
            case RELIEF_APPLICATION -> relief(lines);
            case INCIDENT_CONFIRMATION -> police(lines);
            default -> throw new IllegalArgumentException("Document type has no confirmation fields: " + type);
        };
    }

    private static List<ConfirmationField> idCard(List<ReadLine> lines) {
        var id = FormFieldExtractor.idCard(lines);
        return List.of(
                field("name", "성명", true, id.name(), s -> s),
                field("birthDate", "생년월일", true, id.birthDate(), Object::toString),
                field("issueDate", "발급일", false, id.issueDate(), Object::toString));
    }

    private static List<ConfirmationField> relief(List<ReadLine> lines) {
        ReliefFormFields form = FormFieldExtractor.reliefForm(lines);
        List<ConfirmationField> fields = new ArrayList<>(List.of(
                field("name", "신청인 성명", true, form.name(), s -> s),
                field("victimBank", "피해자 은행", false, form.victimBank(), s -> s),
                field("victimAccount", "피해자 계좌", true, form.victimAccount(), s -> s)));
        List<ReliefFormTransfer> transfers = form.transfers().isEmpty() ? Collections.singletonList(null) : form.transfers();
        for (int i = 0; i < transfers.size(); i++) {
            ReliefFormTransfer t = transfers.get(i);
            int no = i + 1;
            fields.add(field("transfer" + no + "Bank", "이체 " + no + " 받는 은행", false, t == null ? null : t.bank(), s -> s));
            fields.add(field("transfer" + no + "Account", "이체 " + no + " 받는 계좌", false, t == null ? null : t.account(), s -> s));
            fields.add(field("transfer" + no + "Amount", "이체 " + no + " 금액", true, t == null ? null : t.amount(), String::valueOf));
            fields.add(field("transfer" + no + "At", "이체 " + no + " 이체 시각", false, t == null ? null : t.at(), at -> at.format(AT)));
        }
        return fields;
    }

    private static List<ConfirmationField> police(List<ReadLine> lines) {
        PoliceReportFields report = FormFieldExtractor.policeReport(lines);
        List<ConfirmationField> fields = new ArrayList<>(List.of(
                field("caseNumber", "접수번호", true, report.caseNumber(), s -> s),
                field("issuer", "발급 기관", true, report.issuer(), s -> s),
                field("name", "성명", false, report.name(), s -> s),
                field("damageAmount", "피해금액", false, report.damageAmount(), String::valueOf)));
        for (int i = 0; i < report.transfers().size(); i++) {
            PoliceTransfer t = report.transfers().get(i);
            int no = i + 1;
            fields.add(new ConfirmationField("transfer" + no + "Bank", "이체 " + no + " 받는 은행", t.bank(), false, t.seq()));
            fields.add(new ConfirmationField("transfer" + no + "Account", "이체 " + no + " 받는 계좌", t.account(), false, t.seq()));
            fields.add(new ConfirmationField("transfer" + no + "Amount", "이체 " + no + " 금액", String.valueOf(t.amount()), false, t.seq()));
        }
        return fields;
    }

    private static <T> ConfirmationField field(String key, String label, boolean required, Found<T> found, Function<T, String> format) {
        return found == null ? new ConfirmationField(key, label, null, required, null)
                : new ConfirmationField(key, label, format.apply(found.value()), required, found.seq());
    }
}
