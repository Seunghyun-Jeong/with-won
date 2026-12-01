import { ScreenLayout } from '@/components/ScreenLayout'
import { button, field, Card, Notice, Heading } from '@/components/ui'
import { useNavigation } from '@/navigation'

type SupplementScreenProps = {
  persist: (extra?: Record<string, unknown>) => boolean
  setSupplemented: (supplemented: boolean) => void
  supplementText: string
  setSupplementText: (text: string) => void
  supplementFile: string
  chooseFile: (target: string) => void
}

export function SupplementScreen({
  persist,
  setSupplemented,
  supplementText,
  setSupplementText,
  supplementFile,
  chooseFile,
}: SupplementScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="보완 자료 제출"
      footer={
        <button
          className={button}
          disabled={!supplementFile || !supplementText.trim()}
          onClick={() => {
            if (persist({ supplemented: true, supplementText, supplementFile })) {
              setSupplemented(true)
              go('supplemented')
            }
          }}
        >
          보완 제출
        </button>
      }
    >
      <Heading
        title="요청받은 내용을 보완해 주세요"
        description="자율배상 · 신분증 사본 및 사고 경위"
      />
      <Notice title="요청 사유">
        기존 신분증의 글자가 흐릿하고 사고 경위에 이체 확인 과정의 추가 설명이 필요해요.
      </Notice>
      <div className="my-4">
        <Card title="추가할 파일" onClick={() => chooseFile('supplement')}>
          {supplementFile || '선명한 신분증 사본을 선택해 주세요.'}
        </Card>
      </div>
      <label className="block text-sm font-bold">
        사고 경위 보완 · 요청 항목
        <textarea
          className={`${field} min-h-32`}
          aria-label="사고 경위 보완"
          value={supplementText}
          onChange={(e) => setSupplementText(e.target.value)}
          placeholder="거래를 확인한 과정을 작성해 주세요."
        />
      </label>
      <div className="mt-4">
        <Notice title="제출본 보관">
          이 데모에서는 파일명이 브라우저에 저장돼요. 실제 파일은 전송되지 않아요.
        </Notice>
      </div>
    </ScreenLayout>
  )
}
