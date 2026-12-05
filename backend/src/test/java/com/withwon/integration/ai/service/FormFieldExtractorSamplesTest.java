package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.TestFiles.KIM_WOORI;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.Found;
import com.withwon.integration.ai.dto.PoliceReportFields;
import com.withwon.integration.ai.dto.PoliceReportFields.PoliceTransfer;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReliefFormFields;
import com.withwon.integration.ai.dto.ReliefFormFields.ReliefFormTransfer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 진짜 서류의 OCR 줄에서 정답과 같은 값이 나오는지 잰다. 두 자료 모두 저장소에 없는 로컬 전용이라 없으면 건너뛴다.
 * 김우리는 clovaTest가 만든 build/ocr-kim-woori와 정답.json, 과거 사건 25건은 seed/past-cases(신청서 33파일, 확인원 27파일)다.
 * 과거 사건의 알려진 실패(KNOWN_FAILURES)는 OCR이나 PDF 텍스트 추출이 글을 잘못 내놓은 세 건이다. 규칙을 고쳐 이 목록이 달라지면 기대값을 같이 고친다.
 */
class FormFieldExtractorSamplesTest {

    private static final Path OCR = Path.of("build/ocr-kim-woori");
    private static final Path PAST = Path.of("src/main/resources/seed/past-cases");
    private static final JsonMapper JSON = JsonMapper.shared();

    // 읽기 단계가 글을 잘못 내놓은 것이라 값 뽑기 코드로 막을 수 없다(12-05 견본 표시를 뺀 서류로 다시 읽은 결과).
    private static final List<String> KNOWN_FAILURES = List.of(
            // PDF 텍스트 레이어에서 PDFBox가 "합계 54,000,000원"을 "합계 5"와 "4,000,000원" 두 줄로 나눔(2쪽만)
            "PC14/01_피해구제신청서_전자.pdf#2 신청서.거래.금액: got=4000000 want=54000000",
            // 이체 계좌 "1000-4568-2006"을 "1000-44568-2006"으로 읽음
            "PC18/02_사건사고사실확인원.pdf 확인원.이체묶음.계좌: got=false want=true",
            // "계좌(" 를 "계("로 읽어 피해자 계좌 줄을 못 찾음
            "PC19/02_사건사고사실확인원_촬영본.jpg 확인원.피해자계좌: got=null want=1002480852249");

    /** 정답과 다른 것을 모으고 항목별 맞은 수를 센다. */
    private static final class Grade {
        final List<String> diffs = new ArrayList<>();
        final Map<String, int[]> score = new LinkedHashMap<>();

        void check(String where, String key, Object got, Object want) {
            int[] s = score.computeIfAbsent(key, k -> new int[2]);
            s[1]++;
            if (Objects.equals(got, want)) {
                s[0]++;
            } else {
                diffs.add(where + " " + key + ": got=" + got + " want=" + want);
            }
        }

        String summary() {
            StringBuilder sb = new StringBuilder();
            score.forEach((k, s) -> sb.append(String.format("%n  %-14s %d/%d", k, s[0], s[1])));
            return sb.toString();
        }

        void form(String where, ReliefFormFields r, JsonNode victim, List<Tx> txs) {
            check(where, "신청서.이름", value(r.name()), victim.get("name").asString());
            check(where, "신청서.피해자계좌", digits(value(r.victimAccount())), digits(victim.get("acct").asString()));
            check(where, "신청서.피해자은행", value(r.victimBank()), victim.get("bank").asString());
            check(where, "신청서.거래수", r.transfers().size(), txs.size());
            for (int i = 0; i < Math.min(r.transfers().size(), txs.size()); i++) {
                ReliefFormTransfer g = r.transfers().get(i);
                Tx w = txs.get(i);
                String at = where + "#" + (i + 1);
                check(at, "신청서.거래.일시", value(g.at()), w.at);
                check(at, "신청서.거래.금액", value(g.amount()), w.amount);
                check(at, "신청서.거래.은행", value(g.bank()), w.bank);
                check(at, "신청서.거래.계좌", digits(value(g.account())), digits(w.acct));
                check(at, "신청서.거래.예금주", value(g.holder()), w.holder);
            }
        }

        void police(String where, PoliceReportFields r, JsonNode victim, JsonNode pol, List<Tx> txs) {
            check(where, "확인원.이름", value(r.name()), victim.get("name").asString());
            check(where, "확인원.발급번호", value(r.issueNumber()), pol.get("발급번호").asString());
            check(where, "확인원.사건번호", value(r.caseNumber()), pol.get("사건번호").asString());
            check(where, "확인원.발급기관", value(r.issuer()), pol.get("발급기관").asString());
            check(where, "확인원.피해금액", value(r.damageAmount()), pol.get("피해금액").asLong());
            check(where, "확인원.피해자계좌", digits(value(r.victimAccount())), digits(victim.get("acct").asString()));
            // 계좌가 없는 거래(은행 창구 현금 전달)는 사고개요에 이체 묶음으로 나오지 않는다.
            Map<String, Tx> groups = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Tx t : txs) {
                if (t.acct == null) {
                    continue;
                }
                String key = digits(t.acct);
                counts.merge(key, 1, Integer::sum);
                groups.merge(key, t, (a, b) -> new Tx(a.at, a.amount + b.amount, a.bank, a.acct, a.holder));
            }
            check(where, "확인원.이체묶음수", r.transfers().size(), groups.size());
            for (PoliceTransfer g : r.transfers()) {
                Tx w = groups.get(digits(g.account()));
                check(where, "확인원.이체묶음.계좌", w != null, true);
                if (w != null) {
                    check(where, "확인원.이체묶음.은행", g.bank(), w.bank);
                    check(where, "확인원.이체묶음.예금주", g.holder(), w.holder);
                    check(where, "확인원.이체묶음.건수", g.count(), counts.get(digits(g.account())));
                    check(where, "확인원.이체묶음.금액", g.amount(), w.amount);
                }
            }
        }
    }

    /** 정답 거래 한 건. 묶음으로 합칠 때는 첫 거래의 일시와 은행, 계좌, 예금주에 금액만 더한다. */
    private record Tx(LocalDateTime at, long amount, String bank, String acct, String holder) {
    }

    /** 하이픈 위치만 다른 표기는 같은 계좌다(다음 단계도 AccountNumbers.digits로 비교한다). */
    private static String digits(String account) {
        return AccountNumbers.digits(account);
    }

    private static <T> T value(Found<T> found) {
        return found == null ? null : found.value();
    }

    /** 신청서는 쪽마다 사기 계좌 하나라 정답 거래를 계좌별로 묶는다(첫 일시, 금액 합계). */
    private static List<Tx> byAccount(List<Tx> txs) {
        Map<String, Tx> groups = new LinkedHashMap<>();
        for (Tx t : txs) {
            groups.merge(t.acct, t, (a, b) -> new Tx(a.at, a.amount + b.amount, a.bank, a.acct, a.holder));
        }
        return List.copyOf(groups.values());
    }

    // build/ocr-kim-woori와 같은 줄마다 "쪽\tx,y,w,h\t글"
    private static List<ReadLine> readTxt(Path file) throws IOException {
        List<ReadLine> lines = new ArrayList<>();
        for (String l : Files.readAllLines(file)) {
            if (l.isBlank()) {
                continue;
            }
            String[] p = l.split("\t", 3);
            double[] b = Stream.of(p[1].split(",")).mapToDouble(Double::parseDouble).toArray();
            lines.add(new ReadLine(Integer.parseInt(p[0]), new Bbox(b[0], b[1], b[2], b[3]), p[2]));
        }
        return lines;
    }

    private static List<ReadLine> fragments(JsonNode chunks) {
        List<ReadLine> lines = new ArrayList<>();
        for (JsonNode f : chunks.get("fragments")) {
            JsonNode b = f.get("bbox");
            lines.add(new ReadLine(f.get("page").asInt(),
                    new Bbox(b.get("x").asDouble(), b.get("y").asDouble(), b.get("w").asDouble(), b.get("h").asDouble()),
                    f.get("text").asString()));
        }
        return lines;
    }

    @Test
    void 김우리_서류_다섯_개에서_정답과_같은_값을_뽑는다() throws IOException {
        Path answerFile = KIM_WOORI.resolve("정답.json");
        assumeTrue(Files.exists(answerFile) && Files.isDirectory(OCR), "김우리 정답이나 OCR 결과가 없어 건너뜀");
        JsonNode answer = JSON.readTree(answerFile.toFile());
        DateTimeFormatter at = DateTimeFormatter.ofPattern("yyyy. M. d. HH:mm");
        List<Tx> txs = new ArrayList<>();
        for (JsonNode t : answer.get("사기거래")) {
            txs.add(new Tx(LocalDateTime.parse(t.get("at").asString(), at), won(t.get("amount").asString()),
                    t.get("bank").asString(), t.get("acct").asString(), t.get("holder").asString()));
        }
        JsonNode police = answer.get("사건사고사실확인원");
        ((tools.jackson.databind.node.ObjectNode) police).put("피해금액", won(police.get("피해금액").asString()));
        Grade grade = new Grade();

        for (String f : List.of("01_피해구제신청서_1쪽_촬영본.jpg.txt", "01_피해구제신청서_스캔.pdf.txt", "01_피해구제신청서_전자.pdf.txt")) {
            // 1쪽 촬영본은 첫 사기 계좌 한 쪽뿐이다.
            List<Tx> want = f.contains("1쪽") ? txs.subList(0, 1) : txs;
            grade.form("김우리/" + f, FormFieldExtractor.reliefForm(readTxt(OCR.resolve(f))), answer.get("피해자"), want);
        }
        for (String f : List.of("02_사건사고사실확인원.pdf.txt", "02_사건사고사실확인원_촬영본.jpg.txt")) {
            grade.police("김우리/" + f, FormFieldExtractor.policeReport(readTxt(OCR.resolve(f))), answer.get("피해자"), police, txs);
        }

        System.out.println("김우리 서식 값 뽑기" + grade.summary());
        assertThat(grade.diffs).isEmpty();
    }

    // 현금 전달 사건은 은행, 계좌, 예금주가 null이다. Jackson은 null 노드의 asString을 빈 문자열로 준다.
    private static String text(JsonNode node) {
        return node.isNull() ? null : node.asString();
    }

    private static long won(String text) {
        return Long.parseLong(text.replaceAll("\\D", ""));
    }

    @Test
    void 과거_사건_25건에서_알려진_읽기_오류_세_건_말고_정답과_같은_값을_뽑는다() throws IOException {
        assumeTrue(Files.exists(PAST.resolve("cases.json")), "과거 사건 시드(로컬 전용)가 없어 건너뜀");
        Grade grade = new Grade();
        int forms = 0;
        int police = 0;
        for (JsonNode c : JSON.readTree(PAST.resolve("cases.json").toFile()).get("cases")) {
            String id = c.get("id").asString();
            List<Tx> txs = new ArrayList<>();
            for (JsonNode t : c.get("transactions")) {
                txs.add(new Tx(LocalDateTime.parse(t.get("at").asString()), t.get("amount").asLong(),
                        text(t.get("bank")), text(t.get("acct")), text(t.get("holder"))));
            }
            List<Tx> groups = byAccount(txs);
            List<String> files;
            try (Stream<Path> s = Files.list(PAST.resolve("files").resolve(id))) {
                files = s.map(p -> p.getFileName().toString()).sorted().toList();
            }
            JsonNode versions = JSON.readTree(PAST.resolve("ai").resolve(id + ".json").toFile()).get("evidenceVersions");
            assertThat(versions).hasSize(files.size());
            for (int i = 0; i < files.size(); i++) {
                String file = files.get(i);
                JsonNode chunks = versions.get(i).get("extracted_chunks");
                if (chunks == null || chunks.isNull()) {
                    continue;
                }
                String where = id + "/" + file;
                if (file.startsWith("01_")) {
                    forms++;
                    // 촬영본은 쪽마다 파일이 따로라 몇 쪽인지에 맞는 묶음 하나만 정답이다.
                    List<Tx> want = file.contains("_1쪽") ? groups.subList(0, 1)
                            : file.contains("_2쪽") ? groups.subList(1, 2)
                            : file.contains("_3쪽") ? groups.subList(2, 3) : groups;
                    grade.form(where, FormFieldExtractor.reliefForm(fragments(chunks)), c.get("victim"), want);
                } else if (file.startsWith("02_")) {
                    police++;
                    grade.police(where, FormFieldExtractor.policeReport(fragments(chunks)), c.get("victim"),
                            c.get("story").get("police"), txs);
                }
            }
        }

        System.out.println("과거 사건 서식 값 뽑기: 신청서 " + forms + "파일, 확인원 " + police + "파일" + grade.summary());
        assertThat(grade.diffs).containsExactlyElementsOf(KNOWN_FAILURES);
    }
}
