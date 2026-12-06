package com.withwon.customer.evidence.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
@ConditionalOnProperty(name = "withwon.evidence.storage", havingValue = "s3")
class S3ClientConfig {

    // 키 설정 없이 기본 chain을 쓴다(EKS Pod Identity).
    @Bean
    S3Client s3Client() {
        return S3Client.create();
    }
}
