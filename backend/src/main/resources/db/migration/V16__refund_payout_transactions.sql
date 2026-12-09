-- decision_id는 자율배상 결정 FK라 환급 입금에 쓸 수 없다. 환급 신청(applications) 하나에 입금 거래 하나만 생기도록 DB가 보장한다.
ALTER TABLE transactions
    ADD COLUMN application_id BIGINT NULL AFTER decision_id,
    ADD UNIQUE KEY uq_transactions_application_id (application_id),
    ADD CONSTRAINT fk_transactions_application FOREIGN KEY (application_id) REFERENCES applications(id);
