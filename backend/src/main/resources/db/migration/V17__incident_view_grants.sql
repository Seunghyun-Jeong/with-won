-- 다른 직원 담당 사건 열람 권한. 모의 관리자 승인이라 요청과 함께 approved_at(요청 5초 뒤)을 저장하고, 열람 판단은 approved_at <= 지금으로 한다.
CREATE TABLE incident_view_grants (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    incident_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    scope JSON NOT NULL,
    reason TEXT NOT NULL,
    view_until DATE NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    approved_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_incident_view_grants_incident FOREIGN KEY (incident_id) REFERENCES incidents(id),
    CONSTRAINT fk_incident_view_grants_employee FOREIGN KEY (employee_id) REFERENCES employees(id),
    INDEX idx_incident_view_grants_incident_employee (incident_id, employee_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
