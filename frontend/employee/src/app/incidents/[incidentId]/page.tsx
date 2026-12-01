import Link from "next/link";
import styles from "./page.module.css";

export default async function IncidentDetail(props : PageProps<"/incidents/[incidentId]">) {
    //const params = await props.params;
    return(
        <main className={styles.main}>
        <header className={styles.header}>
        <h1>통합 사건 상세</h1>
        
        <div className={styles.headerActions}>
        <button type="button" disabled>피해구제 심사</button>
        <button type="button" disabled>AI 근거 확인</button>
        <button type="button" disabled>절차별 상태</button>
        <Link href="/">
            사건 목록
          </Link>

          <button className={styles.primaryAction} type="button" disabled>보고서 편집</button>
        </div>
        </header>

        <div className={styles.headerActions}>
            <button type="button" disabled>은행 보안 기록</button>
            <button type="button" disabled>증빙 분류 수정</button>
        </div>
        <section className={styles.summary}>
            <div>
            <p className={styles.summaryLabel}>사건번호</p>
            <p className={styles.summaryValue}>-</p>
            </div>
            <div>
            <p className={styles.summaryLabel}>접수일</p>
            <p className={styles.summaryValue}>-</p>
            </div>
            <div>
            <p className={styles.summaryLabel}>피해금액</p>
            <p className={styles.summaryValue}>-</p>
            </div>
            <div>
            <p className={styles.summaryLabel}>확인필요</p>
            <p className={styles.summaryValue}>-</p>
            </div>
        </section>
        
        <div className={styles.content}>
            <div className={styles.column}>
            <section className={styles.panel}>
                <div className={styles.panelHeader}>
                <h2>사건 요약과 타임라인</h2>
                <button type="button" disabled>AI 분석 열기</button>
                </div>
                <p>등록된 사건 요약이 없습니다.</p>
                <hr></hr>
                <div className={styles.panelHeader}>
                <p>표시할 타임라인이 없습니다.</p>
                <button type="button" disabled>타임라인 편집</button>
                </div>
            </section>
            <section className={styles.panel}>
                <h2>증빙 원본</h2>
                <table className={styles.detailTable}>
                    <thead>
                        <tr>
                            <th>자료</th>
                            <th>파일</th>
                            <th>열람</th>
                        </tr>
                    </thead>
                    <tbody>
                        <tr>
                            <td colSpan={3}>표시할 증빙 자료가 없습니다.</td>
                        </tr>
                    </tbody>
                </table>
            </section>

            <section className={styles.panel}>
                <div className={styles.panelHeader}>
                <h2>거래 대조</h2>
                <button type="button" disabled>불일치 검토</button>
                </div>
                <table className={styles.detailTable}>
                    <thead>
                        <tr>
                            <th>거래</th>
                            <th>고객 자료</th>
                            <th>은행 원장</th>
                            <th>대조 결과</th>
                        </tr>
                    </thead>
                    <tbody>
                        <tr>
                            <td colSpan={4}>표시할 거래 대조 내역이 없습니다.</td>
                        </tr>
                    </tbody>
                </table>
            </section>
            </div>

            <div className={styles.column}>
            <section className={styles.panel}>
                <h2>절차별 진행</h2>
                <div className={styles.procedureRow}>
                    <span>환급</span>
                    <span>-</span>
                </div>

                <div className={styles.procedureRow}>
                    <span>자율배상</span>
                    <span>-</span>  
                </div>
            </section>
            
            <section className={styles.panel}>
                <h2>필수 서류</h2>
                <div className={styles.procedureRow}>
                    <span>피해구제신청서</span>
                    <span>-</span>
                </div>
                <div className={styles.procedureRow}>
                    <span>사건사고사실확인원</span>
                    <span>-</span>
                </div>
                <div className={styles.procedureRow}>
                    <span>신분증 사본</span>
                    <span>-</span>
                </div>
                <div className={styles.procedureRow}>
                    <span>자율배상 신청서</span>
                    <span>-</span>
                </div>
            </section>
            
            <section className={styles.panel}>
                <h2>확인과 기록</h2>
                <div className={styles.actionGrid}>
                    <button type="button" disabled>본인 신분증 대조</button>
                    <button type="button" disabled>증빙 불일치</button>
                    <button type="button" disabled>담당자 메모</button>
                    <button type="button" disabled>보완 요청 검토</button>
                </div>

                <div className={styles.actionGrid}>
                    <button className={styles.primaryAction} type="button" disabled>환급·자율배상 심사</button>
                    <button className={styles.primaryAction} type="button" disabled>참고 · 사고 보고</button>
                </div>
            </section>
            </div>
        </div>
        </main>
    )
};