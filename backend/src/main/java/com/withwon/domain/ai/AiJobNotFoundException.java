package com.withwon.domain.ai;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class AiJobNotFoundException extends RuntimeException {

    public AiJobNotFoundException(long jobId) {
        super("AI 작업 " + jobId + "이 없음");
    }
}
