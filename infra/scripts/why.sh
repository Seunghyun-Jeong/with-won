#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# 에러 원인 한 번에 보기 (읽기만, 아무것도 안 바꿈)
#   [배포]       Rollout 상태 + 실패한 자동 검사(AnalysisRun) 측정값
#   [5xx 지표]   Prometheus(Istio) — 서비스·응답코드별 5xx 건수
#   [게이트웨이] 입구 게이트웨이 접근 로그의 5xx 요청 (시각·도메인·URL·코드·어느 버전으로 갔는지)
#   [백엔드]     backend ERROR/Exception — OpenSearch(죽은 카나리 파드 포함), 터널 없으면 살아 있는 파드만
#   [이벤트]     relief-app 경고 이벤트 (재시작·OOM·Probe 실패 등)
#
# 사용: ./scripts/why.sh        최근 30분
#       ./scripts/why.sh 60     최근 60분
#   OpenSearch 까지 보려면 먼저 ./scripts/ui.sh (localhost:15601 터널)
# ---------------------------------------------------------------------------
set -uo pipefail
source "$(dirname "$0")/lib.sh"

MIN="${1:-30}"
NS=relief-app
REGION=$(tfvar region)
PROM_SVC=kube-prometheus-stack-prometheus:9090
OSD=http://localhost:15601

hr() { echo; echo "${GREEN}━━ $* ━━${RESET}"; }

command -v kubectl >/dev/null || die "kubectl 이 없어"
command -v python3 >/dev/null || die "python3 가 없어"
kubectl get ns "$NS" >/dev/null 2>&1 || die "클러스터 접속 안 됨 (AWS 세션·admin_cidrs 확인)"

# ---------------------------------------------------------------------------
read -r -d '' PY_ROLLOUT <<'PY'
import json, sys
for r in json.load(sys.stdin)["items"]:
    s = r.get("status", {})
    name = r["metadata"]["name"]
    phase = s.get("phase", "?")
    mark = {"Healthy": "✅", "Paused": "⏳", "Progressing": "⏳"}.get(phase, "❌")
    print(f"  {mark} {name:<18} {phase:<11} {s.get('message', '')}")
PY

read -r -d '' PY_ANALYSIS <<'PY'
import json, sys
runs = [r for r in json.load(sys.stdin)["items"] if r.get("status", {}).get("phase") in ("Failed", "Error")]
runs.sort(key=lambda r: r["metadata"]["creationTimestamp"])
if not runs:
    print("    없음")
for r in runs[-3:]:
    st = r["status"]
    print(f"    ❌ {r['metadata']['name']}  (생성 {r['metadata']['creationTimestamp']} UTC)")
    print(f"       {st.get('message', '')}")
    for m in st.get("metricResults", []):
        bad = [f"{x.get('finishedAt', '')[11:16]}={x.get('value', '')}"
               for x in m.get("measurements", []) if x.get("phase") != "Successful"]
        if bad:
            print(f"       실패 측정 (UTC 시각=값): {' '.join(bad)}")
PY

read -r -d '' PY_PROM <<'PY'
import json, sys
try:
    res = json.load(sys.stdin)["data"]["result"]
except Exception:
    print("  ⚠️  Prometheus 조회 실패"); sys.exit()
if not res:
    print("  ✅ 5xx 없음")
for r in sorted(res, key=lambda r: -float(r["value"][1])):
    m = r["metric"]
    print(f"  ❌ {m.get('destination_service_name', '?'):<26} {m.get('response_code')}  약 {float(r['value'][1]):.0f}건")
PY

read -r -d '' PY_GW <<'PY'
import re, sys
from datetime import datetime, timedelta
pat = re.compile(r'^\[(?P<t>[^\]]+)\] "(?P<m>\S+) (?P<p>\S+) [^"]*" (?P<c>\d{3}) (?P<f>\S+) .*?'
                 r'"[^"]*" "[^"]*" "[^"]*" "(?P<host>[^"]*)" "[^"]*" (?P<cl>\S+)')
rows = []
for line in sys.stdin:
    m = pat.match(line)
    if m and m["c"].startswith("5"):
        t = datetime.fromisoformat(m["t"].replace("Z", "+00:00")) + timedelta(hours=9)
        to = m["cl"].split("|")[-1].split(".")[0] if "|" in m["cl"] else m["cl"]
        rows.append((t.strftime("%H:%M:%S"), m["c"], m["f"], m["host"], m["m"], m["p"][:70], to))
rows.sort()   # 게이트웨이 파드 2개 로그를 시간순으로
if not rows:
    print("  ✅ 없음")
for r in rows[-30:]:
    print(f"  {r[0]}  {r[1]} {r[2]:<4} {r[3]:<13} {r[4]:<6} {r[5]:<70} → {r[6]}")
if rows:
    print("  (시각 KST · 코드 · Envoy 플래그 · 도메인 · 요청 · 보낸 곳)")
    print("  플래그: -=앱이 직접 5xx 응답  UF/URX=연결 실패  UH=살아 있는 파드 없음  UC/UR=연결 끊김")
    print("  보낸 곳 '-' + 500 = 경로에 연결된 서비스 없음 (HTTPRoute 규칙에 backendRefs 없음)")
PY

read -r -d '' PY_OS <<'PY'
import json, sys
from datetime import datetime, timedelta
try:
    hits = json.load(sys.stdin)["hits"]["hits"]
except Exception:
    print("  ⚠️  OpenSearch 조회 실패 (비밀번호·터널 확인)"); sys.exit()
if not hits:
    print("  ✅ 없음 (OpenSearch, 죽은 파드 포함)")
for h in reversed(hits):
    s = h["_source"]
    k = s.get("kubernetes", {})
    t = datetime.fromisoformat(s["@timestamp"].replace("Z", "+00:00")) + timedelta(hours=9)
    tag = k.get("container_image", "").rsplit(":", 1)[-1]
    print(f"  {t:%H:%M:%S} [{tag}] {k.get('pod_name', '')[-16:]}  {s.get('log', '').strip()[:220]}")
PY

read -r -d '' PY_EVENTS <<'PY'
import json, sys
from datetime import datetime, timedelta, timezone
cut = datetime.now(timezone.utc) - timedelta(minutes=int(sys.argv[1]))
rows = []
for e in json.load(sys.stdin)["items"]:
    ts = e.get("lastTimestamp") or e.get("eventTime") or e["metadata"]["creationTimestamp"]
    t = datetime.fromisoformat(ts.replace("Z", "+00:00"))
    if t >= cut:
        rows.append((t + timedelta(hours=9), e.get("reason", ""), e["involvedObject"]["name"], e.get("message", "")[:120]))
if not rows:
    print("  ✅ 없음")
for t, r, n, m in sorted(rows)[-15:]:
    print(f"  {t:%H:%M:%S}  {r:<20} {n:<40} {m}")
PY

# ---------------------------------------------------------------------------
hr "[배포] Rollout 상태"
kubectl -n "$NS" get rollouts -o json | python3 -c "$PY_ROLLOUT"
echo "  최근 실패한 자동 검사:"
kubectl -n "$NS" get analysisrun -o json | python3 -c "$PY_ANALYSIS"

hr "[5xx 지표] 최근 ${MIN}분 (Istio)"
Q="sum by (destination_service_name, response_code) (increase(istio_requests_total{destination_service_namespace=\"$NS\",response_code=~\"5..\"}[${MIN}m])) > 0"
ENC=$(python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1]))' "$Q")
kubectl get --raw "/api/v1/namespaces/monitoring/services/$PROM_SVC/proxy/api/v1/query?query=$ENC" 2>/dev/null \
  | python3 -c "$PY_PROM"

hr "[게이트웨이] 5xx 요청 (최근 ${MIN}분)"
kubectl -n "$NS" logs -l gateway.networking.k8s.io/gateway-name=relief-gateway \
  --since="${MIN}m" --tail=-1 2>/dev/null | python3 -c "$PY_GW"

hr "[백엔드] ERROR · Exception (최근 ${MIN}분)"
code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 3 "$OSD/api/status" 2>/dev/null || true)
if [ "$code" = "200" ] || [ "$code" = "401" ]; then
  PW=$(aws secretsmanager get-secret-value --region "$REGION" --secret-id a3-dev/logs/opensearch-admin \
    --query SecretString --output text 2>/dev/null)
  BODY=$(cat <<JSON
{"size": 40, "sort": [{"@timestamp": "desc"}],
 "_source": ["@timestamp", "kubernetes.pod_name", "kubernetes.container_image", "log"],
 "query": {"bool": {
   "filter": [{"range": {"@timestamp": {"gte": "now-${MIN}m"}}}],
   "must": [{"query_string": {"query": "kubernetes.container_name:backend AND log:(ERROR OR Exception OR Caused)"}}]}}}
JSON
)
  # 비밀번호는 curl 설정으로 stdin 전달 (명령줄·히스토리에 안 남게)
  printf 'user = "admin:%s"\n' "$PW" | curl -s -K - --max-time 15 \
    -H 'osd-xsrf: true' -H 'Content-Type: application/json' \
    -X POST "$OSD/api/console/proxy?path=a3-logs-*%2F_search&method=POST" -d "$BODY" | python3 -c "$PY_OS"
  unset PW
else
  warn "OpenSearch 터널 없음 → 살아 있는 파드 로그만 (롤백된 카나리 로그는 ./scripts/ui.sh 켜고 다시)"
  out=$(kubectl -n "$NS" logs -l app=relief-backend --since="${MIN}m" --tail=-1 --prefix=true 2>/dev/null \
    | grep -E "ERROR|Exception|Caused by" | tail -30 | cut -c1-260)
  [ -n "$out" ] && echo "$out" || echo "  ✅ 없음"
fi

hr "[이벤트] 경고 (최근 ${MIN}분)"
kubectl -n "$NS" get events --field-selector type=Warning -o json | python3 -c "$PY_EVENTS" "$MIN"

echo
echo "더 보기: Grafana(13000) · Kiali(20001) · Rollouts(13100) · OpenSearch(15601) → ./scripts/ui.sh"