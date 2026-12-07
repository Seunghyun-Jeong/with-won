"use client";

import { Fragment, useState } from "react";
import { documentTypeLabel, type SupplementRequestSummary } from "../../../employee-service";
import { Badge, PageTitle, formatDateTime, type CaseData, type Tone } from "./workspace-shared";
import css from "./case-workspace.module.css";

function statusOf(request: SupplementRequestSummary): { label: string; tone: Tone } {
  if (request.status === "RESPONDED") return { label: "재제출 완료", tone: "green" };
  if (request.dueAt && request.dueAt < new Date().toISOString().slice(0, 19)) return { label: "기한 지남", tone: "red" };
  if (request.status === "SENT") return { label: "고객 답변 대기", tone: "blue" };
  return { label: request.status, tone: "gray" };
}

// 보완 요청 제목은 서버에 따로 저장되지 않아(알림 문구로만 쓰인다) 요청 자료나 안내문 첫 줄로 보여 준다.
function headlineOf(request: SupplementRequestSummary) {
  if (request.requestedItems.length) return request.requestedItems.join(", ");
  const firstLine = request.message.split("\n")[0];
  return firstLine.length > 40 ? `${firstLine.slice(0, 40)}…` : firstLine;
}

export function SupplementSection({ data }: { data: CaseData }) {
  const requests = data.summary.supplementRequests ?? [];
  const [openId, setOpenId] = useState<number>();

  return <>
    <PageTitle title="보완 요청 및 이력" description="AI가 발견한 문제를 직원이 검토하고 고객에게 필요한 자료를 요청합니다."
      action={data.summary.permissions.canEdit && <button type="button" className={css.primary} onClick={data.openSupplement}>보완 요청 작성</button>} />
    <section className={css.card}>
      <h2 className={css.sectionTitle}>보완 요청 이력</h2>
      <table className={css.table}>
        <thead><tr><th>요청 자료·내용</th><th>대상 절차</th><th>발송일</th><th>보완 기한</th><th>상태</th></tr></thead>
        <tbody>
          {requests.length === 0 ? <tr><td colSpan={5} className={css.empty}>
            아직 발송된 보완 요청이 없습니다. 증빙자료 검토 화면 또는 우측 버튼에서 작성할 수 있습니다.</td></tr>
            : requests.map((request) => {
              const status = statusOf(request);
              const open = openId === request.requestId;
              return <Fragment key={request.requestId}>
                <tr>
                  <th scope="row">
                    <button type="button" className={css.secondary} style={{ border: 0, padding: 0, minHeight: 0 }} aria-expanded={open}
                      onClick={() => setOpenId(open ? undefined : request.requestId)}>{open ? "▾" : "▸"} {headlineOf(request)}</button>
                  </th>
                  <td>{[request.refundTarget && "환급", request.compensationTarget && "자율배상"].filter(Boolean).join("·")}</td>
                  <td>{formatDateTime(request.sentAt)}</td>
                  <td>{formatDateTime(request.dueAt).slice(0, 10)}</td>
                  <td><Badge tone={status.tone}>{status.label}</Badge></td>
                </tr>
                {open && <tr><td colSpan={5}>
                  <div className={css.infoBox}>
                    <strong>고객 안내문</strong>
                    <p>{request.message}</p>
                  </div>
                  {request.responses.length === 0 ? <p className={css.note} style={{ marginTop: 12 }}>아직 재제출된 자료가 없습니다.</p>
                    : request.responses.map((response) => <div key={response.responseId} className={css.infoBox} style={{ marginTop: 12 }}>
                      <strong>재제출 · {formatDateTime(response.submittedAt)}</strong>
                      {response.message && <p>{response.message}</p>}
                      <ul>{response.evidenceFiles.map((file) => <li key={file.evidenceVersionId}>
                        {documentTypeLabel(file.documentType)} · {file.fileName} (증빙자료 검토에서 원본 확인)</li>)}</ul>
                    </div>)}
                </td></tr>}
              </Fragment>;
            })}
        </tbody>
      </table>
      <p className={css.note}>재제출 자료는 이 탭에서 확인합니다. 보완 자료가 도착하면 해당 신청 절차는 자동으로 심사로 돌아갑니다.</p>
    </section>
  </>;
}
