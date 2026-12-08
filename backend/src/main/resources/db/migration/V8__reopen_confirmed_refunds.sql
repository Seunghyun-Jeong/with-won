-- 이전 0원 환급은 REFUND_CONFIRMED에서 종료됐지만, 새 흐름은 영업점 결과까지 기다린다.
UPDATE applications
SET closed_at = NULL
WHERE application_type = 'REFUND' AND status = 'REFUND_CONFIRMED';

UPDATE incidents i
SET i.status = 'RECEIVED', i.closed_at = NULL
WHERE i.status = 'CLOSED'
  AND EXISTS (SELECT 1 FROM applications a WHERE a.incident_id = i.id
              AND a.application_type = 'REFUND' AND a.status = 'REFUND_CONFIRMED');
