-- ===========================================================================
-- 개인정보 마스킹 (Fluent Bit Lua 필터)
-- 로그가 노드를 떠나기 전에(OpenSearch 저장 전에) 실행된다.
--
--   주민등록번호  900101-1234567      → ******-*******
--   카드번호      1234-5678-9012-3456 → ****-****-****-3456
--   휴대폰번호    010-1234-5678       → 010-****-5678
--   계좌번호      110-123-456789      → ***-***-******
--
-- 한 건이라도 가렸으면 pii_masked=true 를 붙인다 → OpenSearch 에서 "마스킹된 로그" 검색 가능.
-- Fluent Bit 은 LuaJIT 를 쓴다. %f (경계) 패턴 사용 가능.
-- ===========================================================================

local function stars(s)
  return (s:gsub("%d", "*"))
end

-- 순서가 중요: 긴 패턴(카드) → 주민번호 → 휴대폰 → 계좌(가장 넓은 패턴)
local rules = {
  -- 카드번호 4-4-4-4 (끝 4자리만 남김)
  {
    "%f[%d]%d%d%d%d%-%d%d%d%d%-%d%d%d%d%-(%d%d%d%d)%f[%D]",
    function(last4) return "****-****-****-" .. last4 end,
  },
  -- 주민등록번호 / 외국인등록번호 6-7 (뒷자리 첫 숫자 1~8)
  {
    "%f[%d]%d%d%d%d%d%d%-[1-8]%d%d%d%d%d%d%f[%D]",
    "******-*******",
  },
  -- 휴대폰 010/011/016/017/018/019 (하이픈 있는 형태, 끝 4자리 남김)
  {
    "%f[%d](01[016789])%-%d%d%d%d?%-(%d%d%d%d)%f[%D]",
    function(head, last4) return head .. "-****-" .. last4 end,
  },
  -- 계좌번호: 숫자 3자리+ - 2자리+ - 3자리+ (날짜 2026-11-25 는 마지막이 2자리라 제외)
  {
    "%f[%d]%d%d%d+%-%d%d+%-%d%d%d+%f[%D]",
    stars,
  },
}

local function mask(text)
  local total = 0
  for _, r in ipairs(rules) do
    local n
    text, n = string.gsub(text, r[1], r[2])
    total = total + n
  end
  return text, total
end

-- Fluent Bit 이 레코드마다 호출. 반환 코드 2 = 레코드 수정, 타임스탬프 유지
function mask_pii(tag, timestamp, record)
  local msg = record["log"]
  if type(msg) ~= "string" then
    return 0, timestamp, record
  end

  local masked, n = mask(msg)
  if n == 0 then
    return 0, timestamp, record
  end

  record["log"] = masked
  record["pii_masked"] = true
  record["pii_masked_count"] = n
  return 2, timestamp, record
end
