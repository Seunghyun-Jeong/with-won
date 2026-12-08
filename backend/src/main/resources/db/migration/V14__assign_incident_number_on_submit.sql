-- 사건번호를 사건 생성이 아니라 고객이 제출할 때 매긴다. 초안(DRAFT)은 번호가 없다.
-- UNIQUE는 그대로 두며 MySQL은 NULL이 여럿 있어도 허용한다.
ALTER TABLE incidents MODIFY incident_number VARCHAR(40) NULL;

-- 번호를 매길 때 SELECT ... FOR UPDATE로 잡는 한 줄짜리 잠금 행.
CREATE TABLE incident_number_lock (
    id TINYINT NOT NULL PRIMARY KEY
);

INSERT INTO incident_number_lock (id) VALUES (1);
