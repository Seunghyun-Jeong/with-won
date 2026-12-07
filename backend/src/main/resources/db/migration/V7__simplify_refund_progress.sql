-- 영업점 통지는 환급 신청 상태가 아니라 별도 업무 이력으로 남긴다.
INSERT INTO status_history (incident_id, application_id, employee_id, event_type, from_status, to_status, created_at)
SELECT a.incident_id, a.id, NULL, 'REFUND_BRANCH_NOTICE', 'REFUND_CONFIRMED', 'REFUND_CONFIRMED',
       COALESCE((SELECT MAX(h.created_at) FROM status_history h
                 WHERE h.application_id = a.id AND h.to_status = 'BRANCH_NOTIFIED'), NOW(6))
FROM applications a
WHERE a.application_type = 'REFUND'
  AND a.status IN ('BRANCH_NOTIFIED', 'BRANCH_PAID')
  AND NOT EXISTS (SELECT 1 FROM status_history h
                  WHERE h.application_id = a.id AND h.event_type = 'REFUND_BRANCH_NOTICE');

UPDATE applications
SET status = 'REFUND_CONFIRMED'
WHERE application_type = 'REFUND' AND status IN ('FSS_DECIDED', 'BRANCH_NOTIFIED');

UPDATE applications
SET status = 'REFUNDED', closed_at = COALESCE(closed_at, NOW(6))
WHERE application_type = 'REFUND' AND status = 'BRANCH_PAID';

UPDATE incidents i
SET i.status = 'CLOSED', i.closed_at = COALESCE(i.closed_at, NOW(6))
WHERE i.status <> 'CLOSED'
  AND EXISTS (SELECT 1 FROM applications a WHERE a.incident_id = i.id AND a.application_type = 'REFUND' AND a.status = 'REFUNDED')
  AND NOT EXISTS (SELECT 1 FROM applications a WHERE a.incident_id = i.id
                  AND a.status NOT IN ('REJECTED', 'WITHDRAWN', 'REFUNDED', 'COMPLETED'));
