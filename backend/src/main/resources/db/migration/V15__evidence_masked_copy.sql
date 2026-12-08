-- 개인정보를 가린 서류 사본의 저장 키와 파일 종류. 사본이 아직 없거나 만들지 못한 서류는 둘 다 NULL이다.
-- 사본 종류는 원본 mime_type과 다를 수 있다(이미지는 PNG로 만든다). mime_type은 고객이 보낸 값이라 거기서 유추하지 않는다.
ALTER TABLE evidence_versions
    ADD COLUMN masked_storage_key VARCHAR(500) NULL,
    ADD COLUMN masked_mime_type VARCHAR(100) NULL,
    ADD CONSTRAINT uq_evidence_versions_masked_storage_key UNIQUE (masked_storage_key);
