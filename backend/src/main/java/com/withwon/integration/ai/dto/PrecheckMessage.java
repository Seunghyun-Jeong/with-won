package com.withwon.integration.ai.dto;

/** 사전 점검에서 고객에게 보이는 이유(reasons)나 안내(notices) 한 건. code는 PrecheckReason, PrecheckNotice의 이름이고 message는 한국어 문장이다. */
public record PrecheckMessage(String code, String message) {
}
