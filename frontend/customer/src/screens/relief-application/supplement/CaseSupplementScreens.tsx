import { useRef, useState, useTransition } from 'react'
import { Icon } from '@/components/ui'
import { storeAttachment } from '../application/attachmentStore'
import {
  caseDate,
  incidentDocument,
  requestDate,
  requestDeadline,
  savedSupplement,
  type CaseActivity,
  type CaseEvidence,
  type ReliefCase,
  type SupplementSubmission,
} from '../cases/caseHistory'
import {
  HistoryButton,
  HistoryFacts,
  HistoryLayout,
  HistoryLink,
  HistoryNotice,
  historyCard,
  historyCopy,
  historySubheading,
} from '../cases/HistoryLayout'

export function CaseSupplementDetails({
  item,
  onBack,
  onApply,
  onHistory,
}: {
  item: ReliefCase
  onBack: () => void
  onApply: () => void
  onHistory: () => void
}) {
  return (
    <HistoryLayout
      title="보완 요청"
      heading="추가 서류를 제출해 주세요"
      description="자율배상 심사를 위해 추가 자료가 필요해요."
      onBack={onBack}
      footer={<HistoryButton onClick={onApply}>보완 서류 제출하기</HistoryButton>}
    >
      <div className="rounded-xl bg-[#f4f7f9] p-4">
        <HistoryFacts
          rows={[
            ['접수번호', item.id],
            ['대상 절차', '자율배상'],
          ]}
        />
      </div>
      <HistoryNotice title="제출 기한을 확인해 주세요" tone="warning">
        <HistoryFacts
          rows={[
            ['요청일', requestDate],
            ['제출 기한', requestDeadline],
          ]}
        />
        <p className="mt-2">기한이 지나 신청이 종료되면 다시 신청해야 할 수 있어요.</p>
      </HistoryNotice>
      <section className="space-y-2.5">
        <h3 className={historySubheading}>요청된 서류</h3>
        <div className={`${historyCard} space-y-2`}>
          <p className="font-bold">{item.supplementRequest?.title ?? incidentDocument}</p>
          <h4 className="text-sm font-semibold">요청 사유</h4>
          <p className={historyCopy}>
            {item.request === 'repeat'
              ? '첨부한 확인원에서 접수번호를 확인할 수 없어요. 접수번호가 보이는 사본을 제출해 주세요.'
              : '신고 내용과 피해 거래를 확인할 수 있는 자료가 필요해요.'}
          </p>
        </div>
      </section>
      {item.refund && (
        <HistoryNotice title="피해금 환급은 계속 진행돼요">
          보완 요청이 있는 자율배상만 해당 단계에서 대기해요.
        </HistoryNotice>
      )}
      <HistoryLink title="보완 요청 및 제출 이력" detail="이전 요청과 제출 자료" onClick={onHistory} />
    </HistoryLayout>
  )
}

export function CaseSupplementForm({
  title = incidentDocument,
  onBack,
  onSubmit,
}: {
  title?: string
  onBack: () => void
  onSubmit: (record: SupplementSubmission) => boolean
}) {
  const input = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File>()
  const [note, setNote] = useState('')
  const [fileError, setFileError] = useState('')
  const [submitError, setSubmitError] = useState(false)
  const [submitting, startSubmit] = useTransition()

  function attach(candidate?: File) {
    if (!candidate) return
    const extension = candidate.name.split('.').at(-1)?.toLowerCase()
    const limit =
      extension === 'pdf' ? 20 : extension && ['jpeg', 'jpg', 'png'].includes(extension) ? 10 : 0
    if (!limit || candidate.size <= 0 || candidate.size > limit * 1024 * 1024) {
      setFileError('JPG·PNG 10MB 이하 또는 PDF 20MB 이하의 파일을 선택해 주세요.')
      return
    }
    setFileError('')
    setSubmitError(false)
    setFile(candidate)
  }

  function submit() {
    if (!file || submitting) return
    setSubmitError(false)
    startSubmit(async () => {
      try {
        const attachment = await storeAttachment(file)
        setSubmitError(!onSubmit({
          file: { title, name: attachment.name, size: attachment.size, attachment },
          note: note.trim(),
          submittedAt: new Date().toISOString(),
        }))
      } catch (problem) {
        setFileError(problem instanceof Error ? problem.message : '파일을 첨부하지 못했어요.')
      }
    })
  }

  return (
    <HistoryLayout
      title="보완 서류 제출"
      heading="요청받은 서류를 첨부해 주세요"
      description="제출 전에 파일을 확인해 주세요."
      onBack={onBack}
      footer={
        <HistoryButton onClick={submit} disabled={!file || submitting}>
          {submitting ? '제출 확인 중' : submitError ? '다시 제출하기' : '제출하기'}
        </HistoryButton>
      }
    >
      <div className="rounded-xl bg-[#f4f7f9] p-4">
        <HistoryFacts
          rows={[
            ['대상 절차', '자율배상'],
            ['제출 기한', requestDeadline],
          ]}
        />
      </div>
      <section className="space-y-2.5">
        <h3 className={historySubheading}>제출할 서류</h3>
        <div className={`${historyCard} space-y-3`}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <p className="font-bold">{title}</p>
              <p className={historyCopy}>필수 · 피해 경위 확인 자료</p>
            </div>
            <button
              type="button"
              disabled={submitting}
              className="min-h-11 rounded-lg bg-[#edf5fd] px-3 text-sm font-bold text-[#0864ba] focus-visible:outline-2"
              onClick={() => input.current?.click()}
            >
              {file ? '파일 교체' : '파일 첨부'}
            </button>
            <input
              ref={input}
              type="file"
              className="hidden"
              accept=".jpg,.jpeg,.png,.pdf"
              aria-label="보완 서류 파일 첨부"
              onChange={(event) => {
                attach(event.currentTarget.files?.[0])
                event.currentTarget.value = ''
              }}
            />
          </div>
          {file && (
            <div className="flex items-center gap-2 rounded-lg bg-[#f4f7f9] p-3">
              <span className="shrink-0 text-[#0864ba]">
                <Icon name="file" size={18} />
              </span>
              <span className="min-w-0 flex-1 text-sm font-semibold [overflow-wrap:anywhere]">
                {file.name}
              </span>
              <button
                type="button"
                disabled={submitting}
                className="min-h-9 shrink-0 rounded-md px-2 text-sm font-bold text-[#0864ba] focus-visible:outline-2"
                onClick={() => {
                  setFile(undefined)
                  setFileError('')
                  setSubmitError(false)
                }}
              >
                삭제
              </button>
            </div>
          )}
          <p className={historyCopy}>JPG·PNG 10MB / PDF 20MB</p>
          {fileError && (
            <p className="text-sm text-[#a6372f]" role="alert">
              {fileError}
            </p>
          )}
        </div>
      </section>
      <label className="block space-y-2 text-sm font-bold">
        추가 설명 <span className="font-normal text-[#545d65]">(선택)</span>
        <textarea
          className="min-h-24 w-full rounded-xl border border-[#c9d8e6] bg-white p-3 text-base font-normal focus-visible:outline-2 focus-visible:outline-[#126ac0]"
          value={note}
          disabled={submitting}
          onChange={(event) => setNote(event.currentTarget.value)}
          maxLength={1000}
          placeholder="필요한 경우 추가로 설명해 주세요."
        />
      </label>
      <HistoryNotice title="제출 자료 보관">
        추가 제출 자료는 별도의 이력에 기록돼요.
      </HistoryNotice>
      {submitting && (
        <p role="status" className={historyCopy}>
          제출 결과를 확인하고 있어요.
        </p>
      )}
      {submitError && (
        <div role="alert">
          <HistoryNotice title="서류를 보내지 못했어요" tone="error">
            입력 내용과 첨부 파일은 유지돼요. 다시 시도해 주세요.
          </HistoryNotice>
        </div>
      )}
    </HistoryLayout>
  )
}

export function CaseSupplementStatus({
  item,
  activity,
  onBack,
  onCase,
  onFile,
  onHistory,
}: {
  item: ReliefCase
  activity?: CaseActivity
  onBack: () => void
  onCase: () => void
  onFile: (file: CaseEvidence) => void
  onHistory: () => void
}) {
  const submission = savedSupplement(item, activity)
  if (!submission) return null
  return (
    <HistoryLayout
      title="보완 서류 확인"
      heading="보완 서류를 제출했어요"
      description="추가 서류를 확인하고 있어요."
      onBack={onBack}
      footer={<HistoryButton onClick={onCase}>신청 진행 현황 보기</HistoryButton>}
    >
      <div className="rounded-xl bg-[#f4f7f9] p-4">
        <HistoryFacts
          rows={[
            ['대상 절차', '자율배상'],
            ['제출일', caseDate(submission.submittedAt)],
            ['현재 상태', '추가 서류 확인 중'],
          ]}
        />
      </div>
      <section className="space-y-2.5">
        <h3 className={historySubheading}>제출한 서류</h3>
        <HistoryLink
          title={submission.file.name}
          detail="보완 제출본"
          onClick={() => onFile(submission.file)}
        />
        {submission.note && (
          <p className={`${historyCard} ${historyCopy} whitespace-pre-wrap [overflow-wrap:anywhere]`}>
            {submission.note}
          </p>
        )}
      </section>
      <HistoryNotice title="기존 심사 단계가 유지돼요">
        추가 확인이 필요한 경우 다시 안내해 드려요.
      </HistoryNotice>
      <HistoryLink title="보완 요청 및 제출 이력" detail="이전 요청과 제출 자료" onClick={onHistory} />
    </HistoryLayout>
  )
}

export function CaseSupplementHistory({
  item,
  activity,
  onBack,
  onCurrent,
  onPrevious,
  previous,
}: {
  item: ReliefCase
  activity?: CaseActivity
  onBack: () => void
  onCurrent: () => void
  onPrevious: () => void
  previous?: boolean
}) {
  const submission = savedSupplement(item, activity)
  return (
    <HistoryLayout
      title="보완 요청 및 제출 이력"
      heading={previous ? '이전 보완 요청' : '보완 요청 및 제출 이력'}
      description={item.id}
      onBack={onBack}
      footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}
    >
      {previous ? (
        <HistoryNotice title="이체 내역 확인 자료">
          <HistoryFacts
            rows={[
              ['대상 절차', '피해금 환급'],
              ['제출일', '2026.11.26'],
              ['처리 상태', '처리 완료'],
            ]}
          />
        </HistoryNotice>
      ) : (
        <>
          <HistoryLink
            title={incidentDocument}
            detail={
              submission
                ? `${caseDate(submission.submittedAt)} · 제출 완료`
                : `${requestDeadline}까지 · 제출 필요`
            }
            onClick={onCurrent}
          />
          <HistoryLink title="이체 내역 확인 자료" detail="2026.11.26 · 처리 완료" onClick={onPrevious} />
        </>
      )}
    </HistoryLayout>
  )
}
