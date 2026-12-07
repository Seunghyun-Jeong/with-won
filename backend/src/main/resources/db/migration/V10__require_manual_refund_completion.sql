-- 이전 모의 응답은 영업점 지급 결과를 받자마자 REFUNDED로 종료했다.
-- 아직 사건 전체가 진행 중인 건만 결과 수신(BRANCH_PAID) 단계로 돌려 담당자가 보고서를 확인하고 종료하게 한다.
UPDATE applications a
JOIN incidents i ON i.id = a.incident_id
SET a.status = 'BRANCH_PAID', a.closed_at = NULL
WHERE a.application_type = 'REFUND'
  AND a.status = 'REFUNDED'
  AND i.status <> 'CLOSED'
  AND EXISTS (
      SELECT 1 FROM status_history h
      WHERE h.application_id = a.id
        AND h.event_type = 'REFUND_BRANCH_NOTICE'
  )
  AND EXISTS (
      SELECT 1 FROM status_history h
      WHERE h.application_id = a.id
        AND h.event_type = 'APPLICATION_STATUS'
        AND h.from_status = 'REFUND_CONFIRMED'
        AND h.to_status = 'REFUNDED'
  );
