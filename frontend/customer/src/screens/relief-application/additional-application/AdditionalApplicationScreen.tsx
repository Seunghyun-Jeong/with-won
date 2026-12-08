import { ScreenLayout } from '@/components/ScreenLayout'
import { button, Card, Heading } from '@/components/ui'
import { type Draft } from '@/application'
import { useNavigation } from '@/navigation'

type AdditionalApplicationScreenProps = {
  update: (value: Partial<Draft>) => void
}

export function AdditionalApplicationScreen({ update }: AdditionalApplicationScreenProps) {
  const { go } = useNavigation()
  return (
    <ScreenLayout
      title="절차 추가"
      footer={
        <button
          className={button}
          onClick={() => {
            update({ confirmed: false })
            go('additionalForm')
          }}
        >
          추가 신청 시작
        </button>
      }
    >
      <Heading title="다른 절차를 추가할 수 있어요" description="기존 환급 절차는 계속 진행돼요." />
      <div className="space-y-4">
        <Card title="기존 환급 신청" badge="신청함">
          기존 거래·증빙 · 읽기 전용
        </Card>
        <Card title="자율배상">기존 환급 사건에 자율배상을 추가해요.</Card>
      </div>
    </ScreenLayout>
  )
}
