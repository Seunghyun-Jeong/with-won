package com.withwon.integration.ai.service;

import com.withwon.domain.transaction.OutgoingTransactionProjection;
import com.withwon.domain.transaction.TransactionRepository;
import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.dto.CaseKnown;
import com.withwon.integration.ai.dto.CaseKnown.Payee;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 사건의 보유 정보(CaseKnown: 피해자 이름, 전화, 계좌, 원장 받는 계좌와 예금주 등)를 DB에서 조회하는 한 곳이다.
 *
 * <p>필드별 출처
 * <ul>
 * <li>피해자 이름, 전화: customers</li>
 * <li>피해자 계좌: accounts(그 고객의 모든 계좌)</li>
 * <li>받은 계좌: 고른 출금 거래(TransactionRepository.findSelectedOutgoing)의 counterparty_account(피해 송금 시각순, 같은 계좌는 한 번)</li>
 * <li>예금주: 원장에 컬럼이 없다. 최신 신청서(application_form_versions.form_data)의 fraudAccountDeposits에서 계좌 숫자로 찾고, 없으면 null</li>
 * <li>주소, 메일: 같은 신청서의 applicant</li>
 * <li>지점: 같은 신청서의 victimAccountTransfers(금융회사 + 지점). 없으면 빈 목록</li>
 * <li>주민번호: 신청서에 칸이 없다(생년월일만). 빈 목록이고 주민번호 마스킹은 정규식이 맡는다</li>
 * </ul>
 * form_data의 모양은 팀원의 신청서 저장 코드가 정한다. 요청 모양은 customer.incident.controller.ReliefApplicationFormRequest,
 * 저장 모양은 CustomerIncidentDraftUpdateService의 SavedReliefApplicationForm이다. 키 이름이 바뀌면 이 클래스도 같이 고친다.
 *
 * <p>고객, 계좌가 없거나 이름, 전화가 비면 예외를 던진다. 빈 값으로 넘기면 이름과 계좌가 가명 라벨로 안 바뀐 채 LLM으로 나가므로
 * 마스킹 전에 드러나게 실패시킨다.
 *
 * <p>고른 피해 거래가 없으면 받은 계좌가 빈 목록이다. 업로드 사전 점검은 거래를 고르기 전이나 증빙만으로 신청할 때도 돌기 때문이다.
 * 이래도 안전하다. 아는 계좌가 아니면 번호 마스킹이 7자리 이상 숫자를 가리므로(MaskService) 서류 속 받는 계좌는 그대로 나가지 않고,
 * 예금주 이름은 "예금주" 옆 이름을 Pseudonymizer가 [인물n]으로 바꾼다. 대신 받는 계좌가 [받은계좌n]이 아니라 마스킹된 번호로 보인다.
 */
@Component
public class CaseKnownReader {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate jdbc;
    private final TransactionRepository transactions;

    public CaseKnownReader(JdbcTemplate jdbc, TransactionRepository transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    public CaseKnown read(long incidentId) {
        List<Map<String, Object>> customers = jdbc.queryForList(
                "SELECT c.id, c.name, c.phone FROM incidents i JOIN customers c ON c.id = i.customer_id WHERE i.id = ?", incidentId);
        if (customers.isEmpty()) {
            throw new IllegalStateException("보유 정보를 읽지 못했다. 사건이나 고객이 없다: " + incidentId);
        }
        long customerId = ((Number) customers.get(0).get("id")).longValue();
        String name = (String) customers.get(0).get("name");
        String phone = (String) customers.get(0).get("phone");
        if (name == null || name.isBlank() || phone == null || phone.isBlank()) {
            throw new IllegalStateException("보유 정보를 읽지 못했다. 고객 이름이나 전화가 비었다: " + incidentId);
        }
        List<String> victimAccounts = jdbc.queryForList(
                "SELECT account_number FROM accounts WHERE customer_id = ? ORDER BY id", String.class, customerId);
        if (victimAccounts.isEmpty()) {
            throw new IllegalStateException("보유 정보를 읽지 못했다. 고객 계좌가 없다: " + incidentId);
        }
        List<String> payeeAccounts = transactions.findSelectedOutgoing(incidentId).stream()
                .map(OutgoingTransactionProjection::getCounterpartyAccount).filter(Objects::nonNull).toList();

        JsonNode form = latestForm(incidentId);
        Map<String, String> holders = holdersByAccount(form);
        Map<String, Payee> payees = new LinkedHashMap<>();
        for (String account : payeeAccounts) {
            payees.putIfAbsent(AccountNumbers.digits(account), new Payee(account, holders.get(AccountNumbers.digits(account))));
        }
        JsonNode applicant = form.path("applicant");
        return new CaseKnown(List.of(), name, phone, text(applicant.path("email")), text(applicant.path("address")),
                victimAccounts, new ArrayList<>(payees.values()), branches(form));
    }

    /** 사건의 모든 신청 중 가장 나중에 저장한 신청서. 없으면 빈 객체(주소, 메일, 예금주, 지점이 빈다). */
    private JsonNode latestForm(long incidentId) {
        List<String> forms = jdbc.queryForList(
                "SELECT v.form_data FROM application_form_versions v JOIN applications a ON a.id = v.application_id"
                        + " WHERE a.incident_id = ? ORDER BY v.id DESC LIMIT 1", String.class, incidentId);
        return forms.isEmpty() ? JSON.createObjectNode() : JSON.readTree(forms.get(0));
    }

    private static Map<String, String> holdersByAccount(JsonNode form) {
        Map<String, String> holders = new LinkedHashMap<>();
        for (JsonNode deposit : form.path("fraudAccountDeposits")) {
            String account = AccountNumbers.digits(text(deposit.path("accountInfo")));
            String holder = text(deposit.path("holderName"));
            if (account != null && holder != null) {
                holders.putIfAbsent(account, holder);
            }
        }
        return holders;
    }

    private static List<String> branches(JsonNode form) {
        Set<String> branches = new LinkedHashSet<>();
        for (JsonNode transfer : form.path("victimAccountTransfers")) {
            String bank = text(transfer.path("financialInstitution"));
            String branch = text(transfer.path("branch"));
            if (bank != null && branch != null) {
                branches.add(bank + " " + branch);
            }
        }
        return List.copyOf(branches);
    }

    /** 문자열이 아니거나 빈 값이면 null. */
    private static String text(JsonNode node) {
        return node.isString() && !node.asString().isBlank() ? node.asString().trim() : null;
    }
}
