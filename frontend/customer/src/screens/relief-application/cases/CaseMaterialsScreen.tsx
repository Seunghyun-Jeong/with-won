import { procedureNames, won } from '@/application'
import { Icon } from '@/components/ui'
import { AttachmentPreview } from '../application/DocumentAttachments'
import {
  caseDate,
  savedSupplement,
  type CaseActivity,
  type CaseEvidence,
  type ReliefCase,
} from './caseHistory'
import {
  CaseFacts,
  HistoryButton,
  HistoryFacts,
  HistoryLayout,
  HistoryLink,
  HistoryNotice,
  historyCard,
  historyCopy,
  historySubheading,
} from './HistoryLayout'

export type CaseMaterial =
  | { kind: 'refund' | 'compensation' | 'additional' | 'final'; title: string }
  | { kind: 'evidence'; file: CaseEvidence; supplement?: boolean }

type Props = {
  item: ReliefCase
  activity?: CaseActivity
  onBack: () => void
  onOpen: (material: CaseMaterial) => void
  onSupplement: () => void
}

export function CaseMaterialsScreen({ item, activity, onBack, onOpen, onSupplement }: Props) {
  const supplement = savedSupplement(item, activity)
  const additional = activity?.additional
  const evidence = item.form?.evidence ?? []
  const finalized = ['paid', 'approved', 'declined'].includes(item.compensation)
  const firstSubmission = `최초 제출 · ${caseDate(item.submittedAt)}`
  return (
    <HistoryLayout
      title="제출 서류 확인"
      heading="제출한 신청서 및 서류"
      description="접수 당시의 신청서와 추가로 제출한 자료를 확인해 주세요."
      onBack={onBack}
      footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}
    >
      <CaseFacts item={item} />
      <section aria-labelledby="forms-heading" className="space-y-2.5">
        <h3 id="forms-heading" className={historySubheading}>
          신청서
        </h3>
        <HistoryLink
          title="피해구제 신청서"
          detail={firstSubmission}
          onClick={() => onOpen({ kind: 'refund', title: '피해구제 신청서' })}
        />
        <HistoryLink
          title="자율배상 신청서"
          detail={firstSubmission}
          onClick={() => onOpen({ kind: 'compensation', title: '자율배상 신청서' })}
        />
        {additional && (
          <HistoryLink
            title={`${procedureNames[additional.procedure]} 추가 신청서`}
            detail={`추가 제출 · ${caseDate(additional.submittedAt)}`}
            onClick={() =>
              onOpen({ kind: 'additional', title: `${procedureNames[additional.procedure]} 추가 신청서` })
            }
          />
        )}
        {finalized && (
          <HistoryLink
            title="확정 신청서"
            detail="확정본 · 공개된 정정 이력"
            onClick={() => onOpen({ kind: 'final', title: '확정 신청서' })}
          />
        )}
      </section>
      <section aria-labelledby="evidence-heading" className="space-y-2.5">
        <h3 id="evidence-heading" className={historySubheading}>
          증빙 서류
        </h3>
        {evidence.length ? (
          evidence.map((file) => (
            <HistoryLink
              key={file.title}
              title={file.name}
              detail={`최초 제출 · ${file.title}`}
              action="확인"
              onClick={() => onOpen({ kind: 'evidence', file })}
            />
          ))
        ) : (
          <p className={historyCopy}>
            {item.summary?.documentCount
              ? '이전에 제출한 서류의 파일 정보가 저장되지 않았어요.'
              : '확인할 수 있는 증빙 서류가 없어요.'}
          </p>
        )}
      </section>
      {supplement && (
        <section aria-labelledby="supplement-heading" className="space-y-2.5">
          <h3 id="supplement-heading" className={historySubheading}>
            추가 제출 자료
          </h3>
          <HistoryLink
            title="보완 제출 자료"
            detail={`${caseDate(supplement.submittedAt)} · 제출 이력`}
            onClick={onSupplement}
          />
        </section>
      )}
      <HistoryNotice title="제출한 자료는 읽기 전용이에요.">
        접수 당시의 제출 내역이 표시돼요.
      </HistoryNotice>
    </HistoryLayout>
  )
}

export function CaseMaterialScreen({
  material,
  item,
  activity,
  onBack,
}: Omit<Props, 'onOpen' | 'onSupplement'> & { material: CaseMaterial }) {
  if (material.kind === 'evidence') {
    const { file } = material
    const supplement = savedSupplement(item, activity)
    return (
      <HistoryLayout
        title="증빙 서류 확인"
        heading={file.title}
        description={file.name}
        onBack={onBack}
        footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}
      >
        <div className={`${historyCard} space-y-4`}>
          <span className="grid size-10 place-items-center rounded-xl bg-[#edf5fd] text-[#0864ba]">
            <Icon name="file" />
          </span>
          <HistoryFacts
            rows={[
              ['파일명', file.name],
              ['제출 구분', material.supplement ? '보완 제출본' : '최초 제출본'],
              [
                '제출일',
                caseDate(material.supplement ? (supplement?.submittedAt ?? null) : item.submittedAt),
              ],
              ...(file.size === undefined
                ? []
                : [['파일 크기', `${(file.size / 1024 / 1024).toFixed(1)} MB`] as const]),
            ]}
          />
        </div>
        {file.attachment ? (
          <AttachmentPreview file={file.attachment} filenameTrigger initiallyOpen />
        ) : (
          <HistoryNotice title="파일 정보">이 미리보기에서는 파일 정보만 확인할 수 있어요.</HistoryNotice>
        )}
      </HistoryLayout>
    )
  }

  const additional = material.kind === 'additional' ? activity?.additional : undefined
  const form = additional ?? item.form
  const finalized = material.kind === 'final'
  const compensation =
    material.kind === 'compensation' || finalized || additional?.procedure === 'compensation'
  const incident = finalized && item.example ? '2026-11-18T14:30' : form?.incident
  return (
    <HistoryLayout
      title={finalized ? '확정 신청서 확인' : '제출한 신청서'}
      heading={material.title}
      description={`${item.id} · ${finalized ? '확정본' : `${caseDate(additional?.submittedAt ?? item.submittedAt)} 제출`}`}
      onBack={onBack}
      footer={<HistoryButton onClick={onBack}>확인</HistoryButton>}
    >
      {item.summary && (
        <div className={historyCard}>
          <HistoryFacts
            rows={[
              ['피해 거래', `${item.summary.transactionCount}건`],
              ['피해 금액', won(item.summary.total)],
            ]}
          />
        </div>
      )}
      {form ? (
        <div className={`${historyCard} space-y-4`}>
          <HistoryFacts
            rows={[
              ...(additional?.applicantName ? [['신청인', additional.applicantName] as const] : []),
              ['최초 피해 인지 일시', incident?.replace('T', ' ') || '미기록'],
              ...(compensation && form.directTransfer
                ? [
                    [
                      '피해 거래를 직접 이체했나요?',
                      form.directTransfer === 'yes' ? '네' : '아니요',
                    ] as const,
                  ]
                : []),
            ]}
          />
          <div className="border-t border-[#e6edf3] pt-3">
            <h3 className={historySubheading}>피해 경위</h3>
            <p className={`mt-2 whitespace-pre-wrap [overflow-wrap:anywhere] ${historyCopy}`}>
              {form.story || '기록된 내용이 없어요.'}
            </p>
          </div>
        </div>
      ) : (
        <p className={historyCopy}>이전 신청의 세부 작성 내역이 저장되지 않았어요.</p>
      )}
      {finalized && (
        <HistoryNotice title="공개된 정정 이력">
          최초 피해 인지 시각이 14:40에서 14:30으로 정정되었어요.
        </HistoryNotice>
      )}
      <HistoryNotice title={finalized ? '은행 확정본' : '접수 당시 제출본'}>
        {finalized
          ? '확정된 신청서와 공개된 정정 이력이 표시돼요.'
          : '신청서를 제출했을 때의 내용이에요.'}
      </HistoryNotice>
    </HistoryLayout>
  )
}
