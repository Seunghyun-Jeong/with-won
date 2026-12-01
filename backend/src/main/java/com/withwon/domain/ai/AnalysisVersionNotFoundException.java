package com.withwon.domain.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class AnalysisVersionNotFoundException extends RuntimeException {

    public AnalysisVersionNotFoundException(long versionId) {
        super("분석 버전 " + versionId + "이 없음");
    }
}
