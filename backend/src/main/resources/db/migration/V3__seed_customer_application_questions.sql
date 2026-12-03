INSERT INTO check_items
    (item_code, item_type, stage, sort_order, title, scope, enabled, question, answer_type, answer_options, required, schema_version)
VALUES
    ('FT_ID_LOST_UNREPORTED', 'FAULT', 'BEFORE', 3, '신분증을 잃어버리고 바로 분실신고를 하지 않음', 'INCIDENT', TRUE, '사고 전에 신분증을 잃어버린 적이 있다면 바로 분실신고를 했나요?', 'CHOICE', JSON_ARRAY('YES', 'NO', 'UNKNOWN', 'NA'), TRUE, 'v1'),
    ('FT_ID_COPY_STORED', 'FAULT', 'BEFORE', 4, '신분증 사본을 휴대폰, PC, 클라우드에 저장', 'INCIDENT', TRUE, '사고 전에 신분증 사본(사진, 파일)을 휴대폰, PC, 클라우드에 저장해 두었나요?', 'CHOICE', JSON_ARRAY('YES', 'NO', 'UNKNOWN'), TRUE, 'v1'),
    ('FT_PW_MEMO', 'FAULT', 'BEFORE', 5, '계좌번호와 계좌 비밀번호를 저장(메모)', 'INCIDENT', TRUE, '사고 전에 계좌번호와 계좌 비밀번호를 휴대폰, PC, 클라우드에 저장(메모)해 두었나요?', 'CHOICE', JSON_ARRAY('YES', 'NO', 'UNKNOWN'), TRUE, 'v1'),
    ('FT_NO_LOCK', 'FAULT', 'BEFORE', 6, '휴대폰 잠금 없음', 'INCIDENT', TRUE, '사고 전에 휴대폰에 잠금(패턴, 핀, 비밀번호, 지문, 얼굴)을 설정해 두었나요?', 'CHOICE', JSON_ARRAY('YES', 'NO', 'UNKNOWN'), TRUE, 'v1'),
    ('EX_FAMILY', 'EXCLUSION', 'CONTACT', 7, '가족이나 지인이 한 거래', 'INCIDENT', TRUE, '가족이나 지인이 사고 이체를 했다', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('EX_GOODS', 'EXCLUSION', 'CONTACT', 8, '물건 거래를 가장한 사기(물품대금, 중고거래, 쇼핑몰)', 'INCIDENT', TRUE, '물건을 사고팔다 생긴 사기다(물품대금, 중고거래, 쇼핑몰)', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('EX_SERVICE', 'EXCLUSION', 'CONTACT', 9, '용역을 가장한 사기(중개 수수료, 게임아이템, 취업)', 'INCIDENT', TRUE, '중개 수수료, 게임아이템, 취업처럼 용역을 내세운 사기다', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('EX_ILLEGAL', 'EXCLUSION', 'CONTACT', 10, '불법, 비정상 거래(몸캠, 로맨스 스캠, 조건만남)', 'INCIDENT', TRUE, '몸캠, 로맨스 스캠, 조건만남과 관련된 거래다', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('FT_SMISHING_LINK', 'FAULT', 'LINK_APP', 11, '스미싱 문자나 카톡의 링크를 누름', 'INCIDENT', TRUE, '이 사고와 관련해 문자나 카톡으로 받은 링크(가짜 청첩장, 부고, 택배, 대출 안내 등)를 누른 적이 있나요?', 'CHOICE', JSON_ARRAY('YES', 'NO', 'UNKNOWN'), TRUE, 'v1'),
    ('FT_MALICIOUS_APP', 'FAULT', 'LINK_APP', 12, '출처 모를 앱(원격조정 앱 포함)을 설치, 실행', 'INCIDENT', TRUE, '이 사고와 관련해 앱스토어가 아닌 곳에서 받은 앱(원격조정 앱 포함)을 설치하거나 실행했나요?', 'CHOICE', JSON_ARRAY('YES', 'NO', 'UNKNOWN'), TRUE, 'v1'),
    ('EX_MEDIUM_TRANSFER', 'EXCLUSION', 'INFO', 13, '접근매체를 양도, 양수하거나 질권 설정(전자금융거래법 제6조 제3항)', 'INCIDENT', TRUE, '통장, 카드, OTP 같은 접근매체를 남에게 넘기거나 빌려주거나 담보로 잡혔다', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('FT_GAVE_ID', 'FAULT', 'INFO', 14, '신분증을 줌(사본 사진이나 파일 전송 포함)', 'INCIDENT', TRUE, '신분증(사본 사진, 파일을 문자나 카톡으로 보낸 것 포함)', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('FT_GAVE_PERSONAL', 'FAULT', 'INFO', 15, '개인정보(이름, 주민번호, 휴대폰번호)를 줌', 'INCIDENT', TRUE, '개인정보(이름, 주민번호, 휴대폰번호 등)', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('FT_GAVE_DEVICE', 'FAULT', 'INFO', 16, '휴대폰 등 기기를 줌(빌려준 경우 포함)', 'INCIDENT', TRUE, '휴대폰 등 기기(빌려준 것 포함)', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('FT_GAVE_ACCOUNT_PW', 'FAULT', 'INFO', 17, '계좌번호와 계좌 비밀번호를 줌', 'INCIDENT', TRUE, '계좌번호와 계좌 비밀번호', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('FT_GAVE_SECURITY', 'FAULT', 'INFO', 18, '보안매체(OTP, 보안카드, 인증서)나 그 비밀번호를 줌', 'INCIDENT', TRUE, 'OTP, 보안카드, 인증서나 그 비밀번호', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('FT_GAVE_OTHER', 'FAULT', 'INFO', 19, '그 밖의 전자금융 정보를 줌', 'INCIDENT', TRUE, '그 밖의 전자금융 정보', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('EX_SELF_ORDER', 'EXCLUSION', 'TRANSFER', 20, '피해자가 직접 이체를 지시함(가족 사칭, 협박, 대출사기처럼 제3자가 시킨 경우 포함)', 'TX', TRUE, '사고 이체를 내가 직접 했다(가족 사칭, 협박, 대출사기처럼 누가 시켜서 한 것 포함)', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('EX_LAWSUIT', 'EXCLUSION', 'AFTER', 25, '은행과 소송 중이거나 판결이 확정됨', 'INCIDENT', TRUE, '이 사고로 은행과 소송 중이거나 판결이 났다', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1'),
    ('EX_SETTLED', 'EXCLUSION', 'AFTER', 26, '은행과 화해(합의)가 성립함', 'INCIDENT', TRUE, '이 사고로 은행과 이미 합의했다', 'CHECKBOX', JSON_ARRAY('YES', 'NO'), FALSE, 'v1')
ON DUPLICATE KEY UPDATE item_code = check_items.item_code;
