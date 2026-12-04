"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { compensationReviewHref } from "../../compensation-review-routes";
import {
  confirmApplicationForm, conflictMessage, EmployeeApiError, errorState, getCompensationCheckItems, getEmployeeIncident,
  type IncidentSummary,
} from "../../employee-service";
import { applicationStatusLabel, compensationClosedStatuses } from "../../incident-data";
import styles from "../../page.module.css";
import css from "../compensation-review-ui/compensation-confirm.module.css";
import { ActionLink, InfoCard, WorkspaceTitle } from "../workspace";
import work from "../workspace.module.css";

const maxReasonLength = 500;
const versionTypeLabels: Record<string, string> = { SUBMITTED: "고객 제출", AMENDED: "정정 반영", CONFIRMED: "담당자 확정" };
const answerLabels: Record<string, string> = { YES: "예", NO: "아니요", UNKNOWN: "모름", NA: "해당 없음" };
const groups = [
  { prefix: "EX_", title: "제외 사유" },
  { prefix: "FT_", title: "과실" },
  { prefix: "", title: "기타 문항" },
];
const noInput = "입력 없음";

type Form = {
  firstRecognizedAt: string; incidentDescription: string; additionalNotes: string; answers: { itemCode: string; answer: string }[];
};
type Change = { label: string; before: string; after: string };

const text = (value: unknown) => (typeof value === "string" ? value : "");

// 고객 앱 형식(compensationForm)만 읽는다. 과거 사건 시드의 {answers{}, narrative, ...} 형식은 주인 없는 값이라 앱 형식으로 맞출 예정이다.
function parseForm(formData: string): Form | undefined {
  try {
    const form = (JSON.parse(formData) as { compensationForm?: Record<string, unknown> | null } | null)?.compensationForm;
    if (!form || typeof form !== "object" || !Array.isArray(form.answers)) return undefined;
    const answers = form.answers.map((row: { itemCode?: unknown; answer?: unknown }) => ({ itemCode: text(row?.itemCode), answer: text(row?.answer) }));
    if (answers.some(({ itemCode, answer }) => itemCode === "" || answer === "")) return undefined;
    return {
      firstRecognizedAt: text(form.firstRecognizedAt), incidentDescription: text(form.incidentDescription),
      additionalNotes: text(form.additionalNotes), answers,
    };
  } catch {
    return undefined;
  }
}

const answerText = (answer: string | undefined) => (answer === undefined ? "없음" : answerLabels[answer] ?? answer);

function diff(before: Form, after: Form, nameOf: (itemCode: string) => string): Change[] {
  const changes: Change[] = [];
  const field = (label: string, a: string, b: string) => { if (a !== b) changes.push({ label, before: a || noInput, after: b || noInput }); };
  field("처음 안 시각", before.firstRecognizedAt, after.firstRecognizedAt);
  field("피해 경위", before.incidentDescription, after.incidentDescription);
  field("추가 메모", before.additionalNotes, after.additionalNotes);
  const answerOf = (form: Form, code: string) => form.answers.find(({ itemCode }) => itemCode === code)?.answer;
  const codes = new Set([...before.answers, ...after.answers].map(({ itemCode }) => itemCode));
  for (const code of codes) {
    const a = answerOf(before, code);
    const b = answerOf(after, code);
    if (a !== b) changes.push({ label: nameOf(code), before: answerText(a), after: answerText(b) });
  }
  return changes;
}

export function CompensationApplicationConfirm({ incidentId }: { incidentId: string }) {
  const router = useRouter();
  const [incident, setIncident] = useState<IncidentSummary>();
  const [names, setNames] = useState<Map<string, string>>();
  const [reloadKey, setReloadKey] = useState(0);
  const [message, setMessage] = useState("");
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    (async () => {
      const loaded = await getEmployeeIncident(incidentId, controller.signal, "APPLICATION_VERSIONS");
      if (!loaded.applications) {
        router.replace(`/incidents/status?state=${errorState(new EmployeeApiError(403))}`);
        return;
      }
      const application = loaded.applications.find(({ applicationType }) => applicationType === "COMPENSATION");
      // 같은 문항이 거래별로 여러 줄일 수 있어 코드마다 이름 하나만 둔다.
      const loadedNames = new Map<string, string>();
      if (application) {
        for (const { itemCode, name } of (await getCompensationCheckItems(application.applicationId, controller.signal)).checkItems) {
          loadedNames.set(itemCode, name);
        }
      }
      setNames(loadedNames);
      setIncident(loaded);
    })().catch((error: unknown) => {
      if (controller.signal.aborted) return;
      router.replace(`/incidents/status?state=${errorState(error)}`);
    });
    return () => controller.abort();
  }, [incidentId, router, reloadKey]);

  const back = <ActionLink href={`/incidents/${encodeURIComponent(incidentId)}`}>사건 상세</ActionLink>;
  if (!incident || !names) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle title="자율배상 신청서 검토" />
    <p role="status">자율배상 신청서를 불러오는 중입니다.</p>
  </main>;

  const application = incident.applications?.find(({ applicationType }) => applicationType === "COMPENSATION");
  if (!application) return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="자율배상 신청서 검토" />
    <p>이 사건에는 자율배상 신청이 없습니다.</p>
    <div className={styles.actions}>{back}</div>
  </main>;

  const nameOf = (itemCode: string) => names.get(itemCode) ?? itemCode;
  const versions = (incident.applicationFormVersions ?? [])
    .filter(({ applicationId, versionType }) => applicationId === application.applicationId && versionType !== "DRAFT")
    .sort((a, b) => b.versionNo - a.versionNo);
  const target = versions[0];
  const form = target && parseForm(target.formData);
  const confirmed = target?.versionType === "CONFIRMED";
  const closed = compensationClosedStatuses.includes(application.status);
  // 백엔드 확정 API는 신청 상태를 검사하지 않아 화면이 막는다.
  const lockReason = closed ? "종결된 신청이라 확정할 수 없습니다."
    : application.status === "DRAFT" ? "자율배상 신청서가 아직 제출되지 않았습니다."
    : !incident.permissions.canEdit ? "담당 직원만 신청서를 확정할 수 있습니다." : "";
  const reasonReady = reason.trim() !== "";
  const next = compensationReviewHref(incidentId, "preliminary");

  async function confirm() {
    if (!incident || !target) return;
    setSaving(true);
    setMessage("");
    try {
      await confirmApplicationForm(application!.applicationId, { formVersionId: target.formVersionId, reason, version: incident.version });
      setReason("");
      setMessage("신청서 검토 결과를 확정했습니다.");
      setReloadKey((key) => key + 1);
    } catch (error) {
      if (error instanceof EmployeeApiError && error.status === 409) {
        setMessage(conflictMessage);
        setReloadKey((key) => key + 1);
      } else {
        router.replace(`/incidents/status?state=${errorState(error)}`);
      }
    } finally {
      setSaving(false);
    }
  }

  const changesOf = (index: number) => {
    const previous = versions[index + 1];
    if (!previous) return undefined;
    const after = parseForm(versions[index].formData);
    const before = parseForm(previous.formData);
    return after && before ? diff(before, after, nameOf) : null;
  };

  return <main className={`${styles.main} ${work.compactPage}`}>
    <WorkspaceTitle trail={<span>{incident.incident.incidentNumber}</span>} title="자율배상 신청서 검토"
      description="고객이 제출한 자율배상 신청서를 확인하고 검토 결과를 확정합니다.">
      <b aria-live="polite">{applicationStatusLabel(application.status)}</b>
    </WorkspaceTitle>
    {message && <p role="status">{message}</p>}

    {!target ? <section className={work.panel}><p>제출된 자율배상 신청서가 없습니다.</p></section>
      : !form ? <section className={work.panel}><p>신청서 내용을 읽을 수 없습니다.</p></section>
      : <section className={work.panel}>
        <h2>신청서 내용</h2>
        <div className={css.summary}>
          <InfoCard label="제출본" description={`v${target.versionNo} · ${versionTypeLabels[target.versionType] ?? target.versionType}`} />
          <InfoCard label="처음 안 시각" description={form.firstRecognizedAt || noInput} />
        </div>
        <h3>피해 경위</h3>
        <p>{form.incidentDescription || noInput}</p>
        <h3>추가 메모</h3>
        <p>{form.additionalNotes || noInput}</p>
        {groups.map(({ prefix, title }, index) => {
          const rows = form.answers.filter(({ itemCode }) => groups.slice(0, index).every((other) => !itemCode.startsWith(other.prefix))
            && itemCode.startsWith(prefix));
          return rows.length > 0 && <div key={title} className={css.group}>
            <h3>{title}</h3>
            {rows.map(({ itemCode, answer }) => <div key={itemCode} className={css.line}>
              <p><span className={css.lineName}>{nameOf(itemCode)}</span> · {answerText(answer)}</p>
            </div>)}
          </div>;
        })}
      </section>}

    {versions.length > 0 && <section className={work.panel}>
      <h2>버전 이력</h2>
      {versions.length === 1 && <p>비교할 이전 제출본이 없습니다.</p>}
      {versions.map((version, index) => {
        const changes = changesOf(index);
        return <div key={version.formVersionId} className={css.line}>
          <p><span className={css.lineName}>v{version.versionNo}</span> · {versionTypeLabels[version.versionType] ?? version.versionType}</p>
          {changes === null && <p className={css.meta}>신청서 내용을 읽을 수 없어 이전 제출본과 비교하지 못했습니다.</p>}
          {changes?.length === 0 && <p className={css.meta}>이전 제출본과 바뀐 내용이 없습니다.</p>}
          {changes && changes.length > 0 && <ul>{changes.map(({ label, before, after }) => <li key={label}>{label}: {before} → {after}</li>)}</ul>}
        </div>;
      })}
    </section>}

    {target && form && <section className={work.panel}>
      <h2>검토 결과 확정</h2>
      {confirmed ? <p>제출본 v{target.versionNo} 확정됨</p> : lockReason ? <p>{lockReason}</p> : <>
        <label className={css.field}>확정 사유
          <textarea rows={3} maxLength={maxReasonLength} value={reason} disabled={saving} onChange={(event) => setReason(event.target.value)} />
          <span className={css.count}>{reason.length} / {maxReasonLength}</span>
        </label>
        <div className={styles.actions}>
          <button className={styles.primary} type="button" disabled={saving || !reasonReady} onClick={confirm}>
            {saving ? "저장하는 중" : `제출본 v${target.versionNo} 확정`}
          </button>
        </div>
      </>}
    </section>}

    <div className={styles.actions}>
      <ActionLink href={next} primary={confirmed}>자율배상 심사 열기</ActionLink>
      {back}
    </div>
  </main>;
}
