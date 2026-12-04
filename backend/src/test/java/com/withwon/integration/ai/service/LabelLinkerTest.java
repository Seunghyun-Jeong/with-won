package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.MaskLabel.Kind;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LabelLinkerTest {

    private static LabelLinker person(String value) {
        return new LabelLinker(List.of(new MaskLabel("[피해자]", Kind.PERSON, value)), List.of("[피해자] 본문"));
    }

    private static LabelLinker account(String value) {
        return new LabelLinker(List.of(new MaskLabel("[받은계좌1]", Kind.ACCOUNT, value)), List.of("[받은계좌1] 본문"));
    }

    @Test
    void 받침_있는_값에_받침_없는_조사가_붙으면_고친다() {
        assertThat(person("선미란").display("[피해자]가 송금했다")).isEqualTo("선미란이 송금했다");
    }

    @Test
    void 받침_없는_값에_받침_없는_조사는_그대로() {
        assertThat(person("김우리").display("[피해자]가 송금했다")).isEqualTo("김우리가 송금했다");
    }

    @Test
    void 받침_없는_값에_받침_있는_조사가_붙으면_반대로_고친다() {
        assertThat(person("김우리").display("[피해자]이 송금했다")).isEqualTo("김우리가 송금했다");
    }

    @Test
    void 은는_을를_과와를_고친다() {
        assertThat(person("선미란").display("[피해자]는 [피해자]를 [피해자]와")).isEqualTo("선미란은 선미란을 선미란과");
        assertThat(person("김우리").display("[피해자]은 [피해자]을 [피해자]과")).isEqualTo("김우리는 김우리를 김우리와");
    }

    @Test
    void 로는_ㄴ받침이면_으로() {
        assertThat(person("김우린").display("[피해자]로 보냈다")).isEqualTo("김우린으로 보냈다");
    }

    @Test
    void 로는_ㄹ받침이면_로() {
        assertThat(person("김우릴").display("[피해자]으로 보냈다")).isEqualTo("김우릴로 보냈다");
    }

    @Test
    void 로는_받침_없으면_로() {
        assertThat(person("김우리").display("[피해자]으로 보냈다")).isEqualTo("김우리로 보냈다");
    }

    @ParameterizedTest
    @CsvSource({"482901-01-336410,으로", "482901-01-336413,으로", "482901-01-336416,으로",
            "482901-01-336411,로", "482901-01-336417,로", "482901-01-336418,로",
            "482901-01-336412,로", "482901-01-336414,로", "482901-01-336415,로", "482901-01-336419,로"})
    void 계좌번호는_끝자리_읽는_소리로_로_계열을_정한다(String value, String josa) {
        assertThat(account(value).display("[받은계좌1]로 입금")).isEqualTo(value + josa + " 입금");
        assertThat(account(value).display("[받은계좌1]으로 입금")).isEqualTo(value + josa + " 입금");
    }

    @Test
    void 이나_이랑_이라고를_고친다() {
        assertThat(person("김우리").display("[피해자]이나 [피해자]이랑 [피해자]이라고")).isEqualTo("김우리나 김우리랑 김우리라고");
        assertThat(person("선미란").display("[피해자]나 [피해자]랑 [피해자]라고")).isEqualTo("선미란이나 선미란이랑 선미란이라고");
    }

    @Test
    void 영문은_글자_이름으로_읽어_받침을_정한다() {
        assertThat(person("KIM L").display("[피해자]가")).isEqualTo("KIM L이");
        assertThat(person("KIM A").display("[피해자]이")).isEqualTo("KIM A가");
    }

    @Test
    void 받침을_판단할_수_없으면_조사를_그대로_둔다() {
        assertThat(person("김우리(본인)").display("[피해자]가")).isEqualTo("김우리(본인)가");
        assertThat(person("김우리-").display("[피해자]이")).isEqualTo("김우리-이");
    }

    @Test
    void 한_글자_조사_뒤에_한글이_이어지면_조사로_보지_않는다() {
        assertThat(person("김우리").display("[피해자]이름")).isEqualTo("김우리이름");
        assertThat(person("선미란").display("[피해자]가족")).isEqualTo("선미란가족");
    }

    @Test
    void 보낸_텍스트에_없는_라벨은_라벨과_조사_모두_그대로() {
        LabelLinker linker = new LabelLinker(List.of(new MaskLabel("[피해자]", Kind.PERSON, "선미란")), List.of("본문"));
        assertThat(linker.display("[피해자]가 송금")).isEqualTo("[피해자]가 송금");
    }

    @Test
    void 매핑_없는_대괄호는_라벨과_조사_모두_그대로() {
        LabelLinker linker = new LabelLinker(List.of(), List.of("[Web발신] 본문"));
        assertThat(linker.display("[Web발신]이 왔다")).isEqualTo("[Web발신]이 왔다");
    }
}
