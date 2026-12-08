"""A3 인프라 아키텍처 → draw.io XML

- 좌표는 전부 절대값으로 적고, 컨테이너 안 요소는 상대 좌표로 바꿔 넣는다.
- 연결선은 루트(parent=1)에 두고 꺾이는 지점(points)을 직접 지정한다.
  → 선이 아이콘·글자·컨테이너 제목을 지나가지 않도록 '통로(lane)'만 쓴다.
- 아이콘은 draw.io AWS4 스타일을 풀어 써서, MCP 와 .drawio 파일 양쪽에서 그대로 열린다.
"""
import html
import sys

cells = []
pos = {}
FS = 16

AWS = {
    "users": ("#232F3D", "mxgraph.aws4.users", False),
    "user": ("#232F3D", "mxgraph.aws4.user", False),
    "alb": ("#8C4FFF", "mxgraph.aws4.application_load_balancer", False),
    "waf": ("#DD344C", "waf", True),
    "guardduty": ("#DD344C", "guardduty", True),
    "nat": ("#8C4FFF", "mxgraph.aws4.nat_gateway", False),
    "vpce": ("#8C4FFF", "mxgraph.aws4.endpoints", False),
    "route53": ("#8C4FFF", "route_53", True),
    "ec2": ("#ED7100", "ec2", True),
    "ecr": ("#ED7100", "ecr", True),
    "rds": ("#C925D1", "rds", True),
    "bedrock": ("#01A88D", "bedrock", True),
    "s3": ("#7AA116", "s3", True),
    "sqs": ("#E7157B", "sqs", True),
    "sm": ("#DD344C", "secrets_manager", True),
    "kms": ("#DD344C", "key_management_service", True),
    "cw": ("#E7157B", "cloudwatch_2", True),
    "ct": ("#E7157B", "cloudtrail", True),
    "iam": ("#DD344C", "identity_and_access_management", True),
}


import re as _re
_PARTICLE = _re.compile(r"(?<=[A-Za-z0-9)])\s(은|는|이|가|을|를|와|과|으로|로|만|에서|에는|에|의)(?=[\s,.)<　]|$)")


def clean(s):
    """'a · b' 구분자를 쉼표로, 영문/숫자 뒤 조사 띄어쓰기 붙이기 (ALB 와 → ALB와)"""
    return _PARTICLE.sub(r"\1", s.replace(" · ", ", ").replace("·", ", "))


def esc(s):
    return html.escape(clean(s), quote=True)


import base64 as _b64, os as _os
ICON_DIR = _os.environ.get("A3_ICON_DIR", _os.path.join(_os.path.dirname(_os.path.abspath(__file__)), "icons"))
_SI_COLOR = {"si-grafana": "#F46800", "si-gitlab": "#FC6D26", "si-sonarqubeserver": "#126ED3", "si-opensearch": "#005EB8",
             "si-fluentbit": "#49BDA5", "si-trivy": "#1904DA", "si-langchain": "#1C3C3C", "si-github": "#181717", "si-docker": "#2496ED"}


def _logo_uri(name):
    svg = open(_os.path.join(ICON_DIR, name + ".svg"), encoding="utf-8").read()
    if name in _SI_COLOR:
        svg = svg.replace("<svg ", f'<svg fill="{_SI_COLOR[name]}" ', 1)
    return "data:image/svg+xml," + _b64.b64encode(svg.encode()).decode()


_lc = [0]


def logo(name, x, y, size=26, parent="1"):
    """공식 배포 아이콘(SVG)을 파일 안에 그대로 넣는다 — 인터넷 없이도 보임"""
    _lc[0] += 1
    rx, ry = rel(parent, x, y)
    style = f"shape=image;aspect=fixed;imageAspect=1;verticalLabelPosition=bottom;verticalAlign=top;image={_logo_uri(name)};"
    cells.append(f'<mxCell id="logo{_lc[0]}" value="" style="{style}" vertex="1" parent="{parent}"><mxGeometry x="{rx}" y="{ry}" width="{size}" height="{size}" as="geometry"/></mxCell>')


def rel(parent, x, y):
    px, py = pos.get(parent, (0, 0, 0, 0))[:2]
    return x - px, y - py


TRANSPARENT = _os.environ.get("A3_TRANSPARENT", "1") == "1"   # 배경색 없이 (투명 PNG 용)


def cont(cid, label, x, y, w, h, parent="1", fill="#F7F8FA", stroke="#D5DAE1", font="#1B1F24", dashed=False, size=17, title=True, sw=1):
    rx, ry = rel(parent, x, y)
    if TRANSPARENT:
        fill = "none"
    if title:
        style = f"swimlane;startSize=34;rounded=1;arcSize=2;fillColor={fill};swimlaneFillColor={fill};strokeColor={stroke};fontColor={font};fontSize={size};fontStyle=1;align=left;spacingLeft=12;html=1;container=1;collapsible=0;pointerEvents=0;"
    else:
        style = f"rounded=1;arcSize=4;fillColor={fill};strokeColor={stroke};fontColor={font};html=1;container=1;collapsible=0;pointerEvents=0;"
    if dashed:
        style += "dashed=1;dashPattern=8 4;"
    style += f"strokeWidth={sw};"
    cells.append(f'<mxCell id="{cid}" value="{esc(label if title else "")}" style="{style}" vertex="1" parent="{parent}"><mxGeometry x="{rx}" y="{ry}" width="{w}" height="{h}" as="geometry"/></mxCell>')
    pos[cid] = (x, y, w, h)


def box(cid, title, sub, x, y, w, h, parent="1", fill="#EEF4FF", stroke="#9DB8F2", font="#1B1F24", sw=1, lg=None):
    rx, ry = rel(parent, x, y)
    if TRANSPARENT:
        fill = "none"
    val = f"<b>{esc(title)}</b>" + (f"<br><font style='font-size:13px' color='#4A5160'>{clean(sub)}</font>" if sub else "")
    style = f"rounded=1;arcSize=12;whiteSpace=wrap;html=1;fillColor={fill};strokeColor={stroke};strokeWidth={sw};fontColor={font};fontSize={FS};" + ("spacingLeft=34;" if lg else "")
    cells.append(f'<mxCell id="{cid}" value="{html.escape(val, quote=True)}" style="{html.escape(style, quote=True)}" vertex="1" parent="{parent}"><mxGeometry x="{rx}" y="{ry}" width="{w}" height="{h}" as="geometry"/></mxCell>')
    pos[cid] = (x, y, w, h)
    if lg:
        logo(lg, x + 10, y + (h - 26) / 2, 26, parent)


def icon(cid, kind, title, sub, x, y, parent="1", label="right", size=56):
    """label: right / bottom / left — 선이 지나갈 쪽과 겹치지 않게 고른다."""
    rx, ry = rel(parent, x, y)
    color, shape, res = AWS[kind]
    val = f"<b>{esc(title)}</b>" + (f"<br><font style='font-size:12px' color='#4A5160'>{clean(sub)}</font>" if sub else "")
    lp = {
        "right": "labelPosition=right;verticalLabelPosition=middle;align=left;verticalAlign=middle;spacingLeft=4;",
        "left": "labelPosition=left;verticalLabelPosition=middle;align=right;verticalAlign=middle;spacingRight=4;",
        "bottom": "labelPosition=center;verticalLabelPosition=bottom;align=center;verticalAlign=top;",
    }[label]
    base = f"sketch=0;outlineConnect=0;fontColor=#232F3E;dashed=0;html=1;fontSize=14;fontStyle=0;aspect=fixed;labelPerimeter=1;{lp}"
    if res:
        style = base + f"fillColor={color};strokeColor=#ffffff;shape=mxgraph.aws4.resourceIcon;resIcon=mxgraph.aws4.{shape};"
    else:
        style = base + f"gradientColor=none;fillColor={color};strokeColor=none;pointerEvents=1;shape={shape};"
    cells.append(f'<mxCell id="{cid}" value="{esc(val)}" style="{esc(style)}" vertex="1" parent="{parent}"><mxGeometry x="{rx}" y="{ry}" width="{size}" height="{size}" as="geometry"/></mxCell>')
    pos[cid] = (x, y, size, size)


def text(cid, value, x, y, w, h, size=14, color="#5A626E", bold=False, parent="1", align="left", bg=None):
    rx, ry = rel(parent, x, y)
    style = f"text;html=1;whiteSpace=wrap;align={align};verticalAlign=middle;fontSize={size};fontColor={color};" + ("fontStyle=1;" if bold else "") + (f"labelBackgroundColor={bg};" if bg else "")
    cells.append(f'<mxCell id="{cid}" value="{esc(value)}" style="{style}" vertex="1" parent="{parent}"><mxGeometry x="{rx}" y="{ry}" width="{w}" height="{h}" as="geometry"/></mxCell>')


def badge(cid, label, x, y, w, color, parent="1"):
    """PUBLIC / PRIVATE 같은 알약 모양 표시"""
    rx, ry = rel(parent, x, y)
    style = f"rounded=1;arcSize=50;html=1;fillColor={color};strokeColor=none;fontColor=#FFFFFF;fontSize=12;fontStyle=1;align=center;verticalAlign=middle;"
    cells.append(f'<mxCell id="{cid}" value="{esc(label)}" style="{style}" vertex="1" parent="{parent}"><mxGeometry x="{rx}" y="{ry}" width="{w}" height="22" as="geometry"/></mxCell>')


def tag(cid, title, sub, x, y, w, h, parent, color, lg="k8s-ns"):
    """네임스페이스 이름표 (제목 바 대신 왼쪽 칸에 둬서 위로 들어오는 선과 안 겹치게) + 쿠버네티스 네임스페이스 아이콘"""
    if lg:
        logo(lg, x - 4, y + (h - 24) / 2, 24, parent)
        x, w = x + 24, w - 24
    text(cid, f"<b>{title}</b><br><font style='font-size:12px'>{sub}</font>", x, y, w, h, size=15, color=color, parent=parent)


COLORS = {"main": "#3F4652", "sec": "#C0562E", "data": "#2F6DB5", "ops": "#8A94A6", "mesh": "#466BB0", "cicd": "#1E9E5A"}


def edge(eid, s, t, pts=(), label="", kind="main", exit=None, entry=None, lpos=0.0, loff=(0, 0)):
    color = COLORS[kind]
    dash = "dashed=1;dashPattern=7 4;" if kind in ("sec", "ops") else ""
    sw = 2.6 if kind == "cicd" else 1.8
    style = f"edgeStyle=orthogonalEdgeStyle;rounded=1;arcSize=14;html=1;strokeColor={color};strokeWidth={sw};endArrow=block;endFill=1;endSize=7;fontColor={color};fontSize=13;fontStyle=1;labelBackgroundColor=#FFFFFF;jumpStyle=arc;jumpSize=10;{dash}"
    if exit:
        style += f"exitX={exit[0]};exitY={exit[1]};exitDx=0;exitDy=0;"
    if entry:
        style += f"entryX={entry[0]};entryY={entry[1]};entryDx=0;entryDy=0;"
    p = "".join(f'<mxPoint x="{x}" y="{y}"/>' for x, y in pts)
    arr = f'<Array as="points">{p}</Array>' if pts else ""
    off = f'<mxPoint x="{loff[0]}" y="{loff[1]}" as="offset"/>' if loff != (0, 0) else ""
    cells.append(f'<mxCell id="{eid}" value="{esc(label)}" style="{style}" edge="1" parent="1" source="{s}" target="{t}"><mxGeometry x="{lpos}" relative="1" as="geometry">{arr}{off}</mxGeometry></mxCell>')


