export type DemoAccount = {
  title: string
  number: string
  balance: number
  status?: '지급정지'
}

export const bankLogoPath = '/images/logo/woori-bank-symbol.png'

export const stoppedAccount: DemoAccount = {
  title: 'WON 통장',
  number: '1002-123-456789',
  balance: 2_000_000,
  status: '지급정지',
}

export const demandAccounts: readonly DemoAccount[] = [
  stoppedAccount,
  { title: '우리 급여통장', number: '1002-000-000001', balance: 1_425_800 },
  { title: '우리 생활비통장', number: '1002-000-000002', balance: 386_450 },
]

export const savingsAccounts: readonly DemoAccount[] = [
  { title: 'WON 정기예금', number: '2002-000-000003', balance: 5_000_000 },
  { title: '목표 적금', number: '2002-000-000004', balance: 900_000 },
]

export async function copyAccountNumber(number: string, notify: (message: string) => void) {
  try {
    await navigator.clipboard.writeText(number)
    notify('계좌번호를 복사했어요.')
  } catch {
    notify('계좌번호를 복사하지 못했어요.')
  }
}
