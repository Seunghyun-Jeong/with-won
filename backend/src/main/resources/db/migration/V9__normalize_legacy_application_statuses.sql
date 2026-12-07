-- 복사·기존 DB에 남아 있는 옛 심사 상태를 현재 Application 상태 머신으로 이관한다.
-- 서류·거래 검토 완료 여부는 각각의 검토 데이터에 남으므로 신청 자체는 REVIEW로 통합한다.
UPDATE applications
SET status = 'REVIEW'
WHERE status IN ('SUBMITTED', 'DOC_REVIEW', 'TX_CONFIRMED', 'UNDER_REVIEW');

UPDATE applications
SET status = 'AWAITING_SUPPLEMENT'
WHERE status = 'SUPPLEMENT_REQUESTED';

-- 옛 환급 결과 대기 상태는 금감원 제출 후 응답을 기다리는 단계와 같다.
UPDATE applications
SET status = 'FSS_SUBMITTED'
WHERE application_type = 'REFUND' AND status = 'WAITING_REFUND_RESULT';

-- 금감원 결정 이후의 세부 상태는 현재 환급금 확정 단계로 통합한다.
UPDATE applications
SET status = 'REFUND_CONFIRMED', closed_at = NULL
WHERE application_type = 'REFUND'
  AND status IN ('OBJECTION_PERIOD', 'CLAIM_EXTINGUISHED', 'REFUND_NOTIFIED');
