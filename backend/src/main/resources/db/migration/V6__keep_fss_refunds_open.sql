-- 이전 구현은 금감원 제출만으로 환급 신청과 사건을 종료했다.
-- 환급금 확정·환급 완료를 별도로 진행할 수 있도록 미완료 환급 사건을 다시 연다.
UPDATE applications
SET closed_at = NULL
WHERE application_type = 'REFUND' AND status = 'FSS_SUBMITTED';

UPDATE incidents i
SET i.status = 'RECEIVED', i.closed_at = NULL
WHERE i.status = 'CLOSED'
  AND EXISTS (
      SELECT 1 FROM applications a
      WHERE a.incident_id = i.id
        AND a.application_type = 'REFUND'
        AND a.status = 'FSS_SUBMITTED'
  );
