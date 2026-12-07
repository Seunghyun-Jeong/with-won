import type { CustomerConfirmation } from "../../../employee-service";
import css from "./customer-confirmation.module.css";

type Field = CustomerConfirmation["fields"][number];

const isAmount = (key: string) => key.endsWith("Amount");

function display(key: string, value: string | null) {
  if (!value) return "없음";
  return isAmount(key) ? `${Number(value).toLocaleString("ko-KR")}원` : value;
}

// 고객이 고친 칸은 서류에서 읽은 값과 나란히 보여 원본과 대조하게 하고, 그대로 둔 칸은 접어 둔다.
export function CustomerConfirmationPanel({ confirmation }: { confirmation: CustomerConfirmation | null }) {
  if (!confirmation) return <section className={css.panel}><h3>고객 확인 내용</h3><p className={css.muted}>고객이 이 서류의 내용을 확인하지 않았습니다.</p></section>;
  const edited = confirmation.fields.filter((field) => field.edited);
  const kept = confirmation.fields.filter((field) => !field.edited);
  return <section className={css.panel}>
    <h3>고객 확인 내용 <span className={css.muted}>{new Date(confirmation.confirmedAt).toLocaleString("ko-KR")} 확인</span></h3>
    {edited.length === 0 ? <p className={css.muted}>고객이 고친 칸이 없습니다.</p>
      : <ul className={css.list}>{edited.map((field: Field) => <li key={field.key} className={css.edited}>
        <strong>{field.label}</strong><span className={css.badge}>고객이 수정함</span>
        <span>고객 입력 {display(field.key, field.value)}</span>
        <span className={css.muted}>서류에서 읽은 값 {display(field.key, field.ocrValue)}</span>
      </li>)}</ul>}
    {kept.length > 0 && <details className={css.kept}>
      <summary>수정하지 않은 칸 {kept.length}개</summary>
      <ul className={css.list}>{kept.map((field) => <li key={field.key}>
        <strong>{field.label}</strong><span>{display(field.key, field.value)}</span></li>)}</ul>
    </details>}
  </section>;
}
