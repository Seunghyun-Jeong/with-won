# WAF — 채널 ALB · 업무 ALB 앞단 웹 방화벽 (2026-12-08 적용)

채널 ALB(volpino.site, 고객 화면 + API)와 업무 ALB(withwon.site, 직원 화면 + API) 앞에 AWS WAF 를 붙인다.
ALB 단위로 붙으므로 화면과 `/api` 가 함께 보호된다. GitLab ALB 는 허용 IP 만 열려 있고 git push · CI 의 큰 요청이 규칙에 걸리기 쉬워 제외한다.

## 무엇이 바뀌나

| 파일 | 내용 |
|---|---|
| `envs/dev/20-security/waf.tf` (새 파일) | WAF ACL 2개(channel, work), 규칙 5개씩, CloudWatch 로그 그룹 · 로깅 설정 |
| `envs/dev/20-security/outputs.tf` | `waf_acl_arns` 출력 추가 |
| `scripts/waf-attach.sh` (새 파일) | `~/manifest-repo` ingress.yaml 두 Ingress 에 `alb.ingress.kubernetes.io/wafv2-acl-arn` 넣기 / `--detach` 로 떼기 |

- 45-platform · manifest-values.sh 는 건드리지 않는다. ARN 은 waf-attach.sh 가 20-security output 에서 바로 읽는다
- `20-security` 는 `down` 때 지우지 않는 레이어 → WAF 는 계속 남고, 다음 `up` 에서 새로 생긴 ALB 에도 같은 ARN 으로 자동으로 붙는다

## 규칙

| 순서 | 규칙 | 막는 것 |
|---|---|---|
| 0 | 로그인 요청 제한 | 같은 IP 가 5분에 20번 넘게 로그인 시도 (채널 `/api/v1/auth/customer/login`, 업무 `/api/v1/auth/employee/login`) |
| 1 | AmazonIpReputationList | 알려진 악성 IP · 봇 |
| 2 | CommonRuleSet | XSS, 경로 조작 등. **SizeRestrictions_BODY 는 Count** (증빙 업로드 · 큰 초안 저장이 본문 8KB 제한에 막히지 않게) |
| 3 | KnownBadInputsRuleSet | Log4Shell 등 알려진 공격 패턴 |
| 4 | SQLiRuleSet | SQL 인젝션 |

- `waf_mode = "count"` (기본): 막지 않고 기록만. 처음 켤 때 오탐 확인용
- `waf_mode = "block"`: 실제 차단. 로그에서 정상 요청이 걸리지 않는 걸 확인한 뒤 바꾼다 (`envs/dev/20-security/terraform.tfvars` 에 `waf_mode = "block"` 추가 후 20-security apply)
- 로그: CloudWatch `aws-waf-logs-a3-dev-channel`, `aws-waf-logs-a3-dev-work`. Authorization · Cookie 헤더는 가려서 남긴다
- 비용: 월 약 $20 = ACL 2개 × ($5 + 규칙 5개 × $1) + 요청 100만 건당 $0.6. 시간 단위로 나눠 청구 → 하루 약 $0.66. 20-security 는 down 때 안 지우므로 켜 두는 동안 계속 나온다

## 적용 순서 (최초 1회)

```bash
cd ~/finance-infra

# 1) 켜기 — 20-security plan 에 WAF 6개가 추가로 보이면 yes
#    aws_wafv2_web_acl.apps["channel"], ["work"]
#    aws_cloudwatch_log_group.waf["channel"], ["work"]
#    aws_wafv2_web_acl_logging_configuration.apps["channel"], ["work"]
#    → "6 to add, 0 to change, 0 to destroy" (다른 레이어 변경이 없을 때)
./scripts/infra.sh up

# 2) ALB 에 연결 — ~/manifest-repo ingress.yaml 에 ARN 두 줄이 들어간 diff 가 나온다
./scripts/waf-attach.sh
cd ~/manifest-repo
git commit -am "WAF 연결 (채널·업무 ALB)"
git push            # ArgoCD 1~3분 → LB Controller 가 ALB 에 WAF 연결
```

다음 날부터는 `infra.sh up` 만 하면 된다 (manifest-repo 에 ARN 이 남아 있고, ACL 도 그대로라 새 ALB 에 자동 연결).

## 확인

```bash
# ALB 에 WAF 가 붙었나 (channel · work 각각 ALB ARN 1개씩 나오면 정상)
for k in channel work; do
  ACL=$(aws wafv2 list-web-acls --region ap-northeast-2 --scope REGIONAL \
    --query "WebACLs[?Name=='a3-dev-$k-waf'].ARN" --output text)
  echo "== $k"; aws wafv2 list-resources-for-web-acl --region ap-northeast-2 \
    --resource-type APPLICATION_LOAD_BALANCER --web-acl-arn "$ACL" --output text
done

# 시연 흐름을 한 번 돌린 뒤: 최근 1시간 동안 규칙에 걸린 요청 (count 모드면 COUNT 로 기록됨)
for k in channel work; do
  echo "== $k"
  aws logs filter-log-events --region ap-northeast-2 --log-group-name aws-waf-logs-a3-dev-$k \
    --start-time $(( ($(date +%s) - 3600) * 1000 )) \
    --filter-pattern '{ $.action = "BLOCK" || $.nonTerminatingMatchingRules[0].action = "COUNT" }' \
    --query 'events[].message' --output text \
  | python3 -c 'import sys,json
for l in sys.stdin:
  for part in l.strip().split("\t"):
    if not part: continue
    e=json.loads(part); r=e["httpRequest"]
    hits=[x["ruleId"] for x in e.get("nonTerminatingMatchingRules",[])]+[e["terminatingRuleId"]]
    print(e["action"], r["httpMethod"], r["uri"], hits)'
done
```

- 아무것도 안 나오거나, 걸린 게 공격성 요청뿐이면 → `block` 으로 바꿔도 됨
- 정상 요청(서류 업로드, 초안 저장, 로그인 등)이 나오면 → 그 규칙 이름을 아래처럼 Count 로 빼고 다시 확인

## 문제가 생기면

- **block 뒤 정상 요청이 403** → 위 로그 확인 명령으로 규칙 이름 확인 → `waf.tf` 의 해당 관리형 그룹 `count_rules` 에 규칙 이름 추가 (예: `["SizeRestrictions_BODY", "CrossSiteScripting_BODY"]`) → 20-security apply
- **당장 풀어야 하면** → `waf_mode = "count"` 로 20-security apply (차단 해제, 기록은 계속)
- **ALB 에서 아예 떼기** → `./scripts/waf-attach.sh --detach` → commit · push. 값이 `none` 으로 바뀐다
  (어노테이션을 그냥 지우면 LB Controller 는 기존 연결을 그대로 둔다)
- **WAF 자체를 지우기** → 먼저 `--detach` 로 떼고 반영된 뒤 `waf.tf` 삭제 → 20-security apply
  (manifest-repo 에 ARN 이 남은 채 ACL 만 지우면 다음 up 때 Ingress 가 에러로 멈춘다)
- **20-security apply 가 로깅 설정에서 권한 오류** → WAF 로그용 CloudWatch 리소스 정책을 만들 권한(logs:PutResourcePolicy)이 필요. 관리자 역할로 apply
- **manifest-values.sh --switch 를 다시 돌린 경우** → ingress.yaml 이 zip 기준으로 돌아가 WAF 줄이 빠진다 → `./scripts/waf-attach.sh` 다시 실행
