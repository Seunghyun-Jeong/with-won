package com.withwon.global.util;

public final class BankNames {

    private BankNames() {
    }

    /**
     * 은행 이름은 공백, "은행", 앞 영문 약칭(KB, NH, IBK, SC, KEB)을 떼고 비교한다("KB국민은행"과 "국민은행"이 같다).
     * 양쪽 다 비어 있으면(ATM 출금, 서류에 안 적힘) 같은 것으로 치지 않는다. 거래 대조와 업로드 사전 점검이 같이 쓴다.
     */
    public static boolean same(String a, String b) {
        String left = normalize(a);
        return left != null && !left.isEmpty() && left.equals(normalize(b));
    }

    private static String normalize(String name) {
        return name == null ? null : name.replaceAll("\\s", "").replace("은행", "").replaceFirst("^[A-Z]+", "");
    }
}
