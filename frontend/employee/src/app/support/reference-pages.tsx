import { supportHref, supportSections } from "../support-routes";
import { relatedSites } from "./reference-data";
import { Icon, Panel, SupportLink, SupportPage } from "./support-ui";
import css from "./support.module.css";

const permissions = [
  ["사건 목록", "내 담당 사건의 진행 상태 조회", "마스킹된 기본 정보 조회"],
  ["사건 상세", "업무 권한에 따라 상세 조회·수정", "상세 조회·수정 제한"],
  ["증빙 원본·내부 메모", "업무 권한에 따라 열람", "원본 및 내부 메모 열람 제한"],
  ["열람 권한 문의", "제한 자료는 업무 권한 확인", "다른 직원 담당 사건의 원본은 헬프데스크 문의"],
];

const requestDetails = [
  ["사건번호", "업무상 확인할 사건 식별자"],
  ["요청 범위", "필요한 자료 또는 화면"],
  ["업무 사유·기간", "열람 목적과 필요한 기간"],
];

export function Permissions({ historyHref }: { historyHref: string }) {
  return <SupportPage title={supportSections.permissions} trail="직원 시스템"
    description="사건 배정 여부와 업무 권한에 따른 자료 조회 범위를 확인합니다."
    actions={<>
      <SupportLink href={supportHref("retention")} icon="arrow-header">자료별 보관기간</SupportLink>
      <SupportLink href="/" icon="back" leading>사건 목록</SupportLink>
    </>}>
    <div className={css.permissionGrid}>
      <Panel title="사건별 열람·수정 권한" description="사건 배정 및 부여된 업무 권한에 따라 상세 자료를 열람합니다.">
        <div className={css.tableScroll}>
          <table className={`${css.table} ${css.permissionTable}`} aria-label="사건별 열람·수정 권한">
            <thead><tr><th scope="col">자료·업무</th><th scope="col">담당 사건</th><th scope="col">미배정·다른 직원의 담당 사건</th></tr></thead>
            <tbody>{permissions.map(([label, assigned, other]) =>
              <tr key={label}><th scope="row">{label}</th><td>{assigned}</td><td>{other}</td></tr>)}</tbody>
          </table>
        </div>
        <p className={css.tableNote}>원본 열람과 수정은 배정 및 업무 권한에 따릅니다.</p>
      </Panel>
      <aside id="contact" className={`${css.panel} ${css.contactPanel}`}>
        <span className={css.badge}>추가 권한이 필요한 경우</span>
        <h2>관리자에게 문의</h2>
        <p>다른 직원이 담당하는 사건이나 열람이 제한된 원본은 사내 헬프데스크에 문의하세요.</p>
        <div className={css.contactDetails}>
          <h3>문의에 포함할 정보</h3>
          <dl>{requestDetails.map(([term, detail]) => <div key={term}><dt>{term}</dt><dd>{detail}</dd></div>)}</dl>
          <p>문의에는 고객 식별정보나 증빙 원본을 첨부하지 마세요.</p>
        </div>
      </aside>
    </div>
    <Panel title="자료 취급" description="공유 자료는 식별정보를 가리고, 원본 열람과 결정 변경은 사건 처리 이력에서 확인하세요.">
      <div className={`${css.actions} ${css.panelActions}`}>
        <SupportLink href={supportHref("retention")} icon="arrow-white" primary>자료별 보관기간</SupportLink>
        <SupportLink href={historyHref} icon="arrow">사건 처리 이력</SupportLink>
      </div>
    </Panel>
  </SupportPage>;
}

const statutoryRetention = [
  { type: "전자금융거래 기록", period: "5년 / 1년", scope: "건당 1만 원 초과 5년, 1만 원 이하 1년 등 기록 종류별 적용",
    url: "https://law.go.kr/lsLinkCommonInfo.do?lsJoLnkSeq=1021242499" },
  { type: "개인정보처리시스템 접속기록", period: "1년 이상 / 해당 시 2년 이상",
    scope: "고유식별정보·민감정보 처리 등 확보조치 기준 제8조에 해당하면 2년 이상",
    url: "https://www.law.go.kr/행정규칙/개인정보의안전성확보조치기준" },
  { type: "이용자계좌 등 임시조치 기록", period: "임시조치일부터 5년", scope: "임시조치 관련 통지·해제 및 본인확인 내역에 적용",
    url: "https://www.law.go.kr/LSW/lsLinkCommonInfo.do?chrClsCd=010202&lspttninfSeq=190319" },
];

const internalRetention = [
  { type: "고객 제출 증빙 원본", period: "내부 기준 확인", scope: "신청서·신분증 사본·녹음 등은 보유 목적과 내부 정책에 따릅니다." },
  { type: "AI 분석·직원 수정본", period: "내부 기준 확인", scope: "AI 원본과 직원 수정본을 버전별로 관리합니다." },
  { type: "심사·결정·변경 감사 이력", period: "내부 기준 확인", scope: "업무 이력에 적용합니다. 개인정보처리시스템 접속기록은 위 기준을 적용합니다." },
];

function RetentionTable({ rows, label }: {
  rows: readonly { type: string; period: string; scope: string; url?: string }[]; label: string;
}) {
  const hasSources = rows.some((row) => row.url);
  return <div className={css.tableScroll}>
    <table className={`${css.table} ${css.retentionTable}`} aria-label={label}>
      <thead><tr><th scope="col">자료 유형</th><th scope="col">보관기간</th><th scope="col">적용 범위</th>{hasSources && <th scope="col">근거</th>}</tr></thead>
      <tbody>{rows.map(({ type, period, scope, url }) => <tr key={type}>
        <th scope="row">{type}</th><td><strong>{period}</strong></td><td>{scope}</td>
        {hasSources && <td>{url && <SupportLink href={url} icon="external" label={`${type} 법령 원문 (새 탭)`} external>원문</SupportLink>}</td>}
      </tr>)}</tbody>
    </table>
  </div>;
}

export function Retention() {
  const contact = `${supportHref("permissions")}#contact`;
  return <SupportPage title={supportSections.retention} description="자료 유형별 법정 기준과 내부 보관정책을 확인합니다."
    actions={<SupportLink href={contact} icon="arrow">권한·관리자 문의</SupportLink>}>
    <Panel title="법정 보존 기준" description="자료가 아래 유형에 해당하는 경우에 적용됩니다.">
      <RetentionTable rows={statutoryRetention} label="법정 보존 기준" />
    </Panel>
    <Panel title="내부 보관정책 확인" description="내부 보관기간은 시스템 관리자에게 확인하세요.">
      <RetentionTable rows={internalRetention} label="내부 보관정책 확인" />
    </Panel>
    <aside className={css.notice}>
      <h2><Icon name="info" />보관기간이 끝나면</h2>
      <p>개인정보가 불필요해지면 지체 없이 파기합니다. 다른 법령에 따른 보존 의무가 있는 자료는 예외입니다.</p>
      <div className={css.actions}>
        <SupportLink href="https://www.law.go.kr/법령/개인정보보호법/제21조" icon="external" external>개인정보 보호법 제21조</SupportLink>
        <SupportLink href={contact} icon="arrow">관리자 문의 안내</SupportLink>
      </div>
    </aside>
  </SupportPage>;
}

export function RelatedSites() {
  return <SupportPage title={supportSections.sites} description="피해구제, 공시 확인, 신고, 법령 검토에 필요한 공식 사이트를 업무별로 찾습니다.">
    <div className={css.siteGrid}>{relatedSites.map(({ title, description, links }) =>
      <Panel key={title} title={title} description={description}>
        <ul className={css.siteList}>{links.map(({ title: name, description: detail, url }) =>
          <li className={css.siteRow} key={name}>
            <span className={css.siteIcon}><Icon name="link" /></span>
            <div><h3>{name}</h3><p>{detail}</p><span>{new URL(url).hostname}</span></div>
            <SupportLink href={url} icon="external-site" label={`${name} 열기 (새 탭)`} external>사이트 열기</SupportLink>
          </li>)}</ul>
      </Panel>)}</div>
    <aside className={`${css.notice} ${css.siteNotice}`}>
      <Icon name="external-notice" />
      <div><h2>공식 사이트에서 열립니다</h2><p>내부 사건 자료와 고객정보는 은행이 승인한 업무 절차에 따라 다룹니다.</p></div>
    </aside>
  </SupportPage>;
}

export function HelpContacts({ fromLogin }: { fromLogin: boolean }) {
  const faq = fromLogin ? `${supportHref("faq")}?from=login` : supportHref("faq");
  return <SupportPage title="전화번호부" trail="헬프데스크" description="직원 계정과 업무 권한 문의 경로를 확인합니다."
    actions={<SupportLink href={faq} icon="back" leading>자주 묻는 질문</SupportLink>}>
    <Panel title="사내 문의">
      <ul className={css.contactList}>
        <li><strong>직원 계정·비밀번호</strong><p>사내 포털의 IT 헬프데스크 연락처를 이용하세요.</p></li>
        <li><strong>사건 열람·수정 권한</strong><p>소속 부서 관리자 또는 시스템 관리자에게 문의하세요.</p>
          <SupportLink href={`${supportHref("permissions")}#contact`} icon="arrow">문의 안내</SupportLink></li>
      </ul>
    </Panel>
  </SupportPage>;
}
