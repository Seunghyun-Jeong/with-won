import { Notice, Timeline, Heading } from '@/components/ui'

export function ApplicationReceipt({ title, caseId }: { title: string; caseId: string }) {
  return (
    <>
      <Heading
        title={title}
        description="접수한 절차의 현재 단계와 다음 단계를 확인할 수 있어요."
      />
      <Notice title="사건번호" cyan>
        <p className="mb-2 text-2xl font-bold">{caseId}</p>브라우저 데모 ·{' '}
        {new Date().toLocaleString('ko-KR')}
      </Notice>
      <h3 className="mb-3 mt-5 font-bold">절차별 진행</h3>
      <div className="space-y-3">
        <Timeline title="환급" status="접수 완료" />
        <Timeline title="자율배상" status="접수 완료" />
        <Notice>
          처리 기간은 신청 절차와 서류 확인 상황에 따라 달라져요.
          <br />이 화면은 실제 접수가 아닌 브라우저 데모예요.
        </Notice>
      </div>
    </>
  )
}
