import { useState } from 'react'
import { won } from '@/application'
import { ScreenLayout } from '@/components/ScreenLayout'
import { Icon } from '@/components/ui'
import { useNavigation } from '@/navigation'
import {
  bankLogoPath,
  copyAccountNumber,
  demandAccounts,
  savingsAccounts,
  type DemoAccount,
} from './demoAccounts'

type AllAccountsScreenProps = {
  easy: boolean
  balanceHidden: boolean
  setBalanceHidden: (hidden: boolean) => void
  notify: (message: string) => void
  realAccounts?: DemoAccount[]
  accountMessage?: string
  onAccountRetry?: () => void
}

const accountGroups = [
  { id: 'demand-accounts', title: '입출금', accounts: demandAccounts },
  { id: 'savings-accounts', title: '예적금', accounts: savingsAccounts },
].map((group) => ({
  ...group,
  total: group.accounts.reduce((sum, account) => sum + account.balance, 0),
}))

const focus = 'focus-visible:outline-2 focus-visible:outline-inset focus-visible:outline-[#136bbb]'

function AccountListCard({
  account,
  balanceHidden,
  easy,
  notify,
}: Pick<AllAccountsScreenProps, 'balanceHidden' | 'easy' | 'notify'> & { account: DemoAccount }) {
  const { go } = useNavigation()

  return (
    <li className={`overflow-hidden rounded-2xl border bg-white ${account.status ? 'border-[#d9939c] border-l-4 border-l-[#b62539]' : 'border-[#dce5ee]'}`}>
      <div className="p-3.5">
        <div className="flex items-start gap-2.5">
          <img src={bankLogoPath} width={32} height={32} alt="" className="size-8 shrink-0 object-contain" />
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <h3 className={`font-bold break-keep ${easy ? 'text-xl' : 'text-base'}`}>{account.title}</h3>
              {account.status && (
                <span className={`rounded-full bg-[#b62539] px-2.5 py-1 font-bold whitespace-nowrap text-white ${easy ? 'text-base' : 'text-sm'}`}>
                  {account.status} 계좌
                </span>
              )}
            </div>
            <div className="flex flex-wrap items-center gap-x-1 text-[#586777]">
              <span className={`tabular-nums ${easy ? 'text-base' : 'text-sm'}`}>{account.number}</span>
              <button
                type="button"
                aria-label={`${account.title} 계좌번호 복사`}
                className={`grid size-8 place-items-center rounded-lg ${focus}`}
                onClick={() => copyAccountNumber(account.number, notify)}
              >
                <Icon name="copy" size={16} />
              </button>
            </div>
          </div>
        </div>
        <div className="mt-2 flex items-center justify-end gap-2">
          <p className={`font-bold tabular-nums ${easy ? 'text-[21px]' : 'text-lg'} ${balanceHidden ? 'text-[#596979]' : 'text-[#243649]'}`}>
            {balanceHidden ? '잔액 숨김' : won(account.balance)}
          </p>
          {account.status && (
            <button type="button" disabled className={`min-h-9 shrink-0 rounded-full bg-[#fcebef] px-3 font-bold whitespace-nowrap text-[#982336] ${easy ? 'text-base' : 'text-sm'}`}>
              이체 불가
            </button>
          )}
        </div>
      </div>
      {account.status && (
        <button
          type="button"
          onClick={() => go('reliefSubmission')}
          className={`flex min-h-11 w-full items-center justify-between gap-2 border-t border-[#e3edf9] bg-[#edf5ff] px-3.5 py-2 text-left font-bold break-keep text-[#145eac] ${easy ? 'text-base' : 'text-sm'} ${focus}`}
        >
          WithWon 피해구제 신청
          <Icon name="arrow" size={17} />
        </button>
      )}
    </li>
  )
}

export function AllAccountsScreen({ easy, balanceHidden, setBalanceHidden, notify, realAccounts, accountMessage,
  onAccountRetry }: AllAccountsScreenProps) {
  const [showOtherBanks, setShowOtherBanks] = useState(false)
  const groups = realAccounts === undefined ? accountGroups : [{
    id: 'customer-accounts', title: '우리은행 계좌', accounts: realAccounts,
    total: realAccounts.reduce((sum, account) => sum + account.balance, 0),
  }]
  const totalBalance = groups.reduce((sum, group) => sum + group.total, 0)

  return (
    <ScreenLayout title="전체계좌조회" variant="menu" largeTitle={easy}>
      <div className="px-4 pt-3 pb-6 text-[#273747]">
        <div role="group" aria-label="금융기관 선택" className="grid grid-cols-2 gap-1 rounded-xl bg-[#edf2f7] p-1">
          {['우리은행', '다른금융'].map((label, index) => {
            const selected = showOtherBanks === (index === 1)
            return (
              <button
                key={label}
                type="button"
                aria-pressed={selected}
                onClick={() => setShowOtherBanks(index === 1)}
                className={`min-h-11 rounded-lg font-bold ${easy ? 'text-lg' : 'text-base'} ${selected ? 'bg-white text-[#155a9b] shadow-sm' : 'text-[#526577]'} ${focus}`}
              >
                {label}
              </button>
            )
          })}
        </div>

        {showOtherBanks ? (
          <p className={`mt-4 rounded-2xl bg-[#f2f6fa] px-4 py-8 text-center text-[#526577] ${easy ? 'text-lg' : 'text-base'}`}>
            연결된 다른 금융 계좌가 없어요.
          </p>
        ) : accountMessage ? (
          <div role="status" className="mt-4 rounded-xl bg-[#edf5fd] p-4 text-sm">
            {accountMessage}
            {onAccountRetry && <button type="button" className="ml-2 min-h-11 font-semibold underline" onClick={onAccountRetry}>다시 조회</button>}
          </div>
        ) : (
          <>
            <section aria-label="계좌 잔액 요약" className="mt-4 rounded-2xl bg-[#eaf3fb] p-4">
              <div className="flex flex-wrap items-center justify-between gap-1">
                <h2 className={`font-semibold text-[#40576c] ${easy ? 'text-lg' : 'text-sm'}`}>총 금액</h2>
                <button
                  type="button"
                  role="switch"
                  aria-checked={balanceHidden}
                  onClick={() => setBalanceHidden(!balanceHidden)}
                  className={`flex min-h-11 items-center gap-2 rounded-lg font-semibold text-[#40576c] ${easy ? 'text-base' : 'text-sm'} ${focus}`}
                >
                  금액 숨김
                  <span aria-hidden="true" className={`flex h-6 w-11 shrink-0 items-center rounded-full p-0.5 ${balanceHidden ? 'justify-end bg-[#176cc1]' : 'bg-[#758696]'}`}>
                    <span className="size-5 rounded-full bg-white" />
                  </span>
                </button>
              </div>
              <p className={`font-bold tabular-nums ${easy ? 'text-[28px]' : 'text-2xl'}`}>
                {balanceHidden ? '금액 숨김' : won(totalBalance)}
              </p>
              <p className={`mt-1 text-[#526577] ${easy ? 'text-base' : 'text-xs'}`}>시연용 계좌 및 잔액</p>
            </section>

            <div role="group" aria-label="계좌 종류로 이동" className="mt-4 flex flex-wrap gap-2">
              {groups.map(({ id, title }) => (
                <button
                  key={id}
                  type="button"
                  aria-controls={id}
                  onClick={() => document.getElementById(id)?.scrollIntoView({
                    block: 'start',
                    behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth',
                  })}
                  className={`min-h-10 rounded-full border border-[#ccdfee] bg-[#f3f8fd] px-4 font-bold text-[#155a9b] ${easy ? 'text-lg' : 'text-sm'} ${focus}`}
                >
                  {title}
                </button>
              ))}
            </div>

            {groups.map(({ id, title, accounts, total }) => (
              <section key={id} id={id} aria-labelledby={`${id}-title`} className="mt-4 scroll-mt-3">
                <div className="mb-2 flex flex-wrap items-center justify-between gap-2 border-b border-[#dce5ee] px-1 py-2">
                  <h2 id={`${id}-title`} className={`font-bold ${easy ? 'text-xl' : 'text-base'}`}>
                    {title} <span className="text-[#176cc1]">{accounts.length}</span>
                  </h2>
                  <span className={`font-semibold tabular-nums text-[#526577] ${easy ? 'text-base' : 'text-sm'}`}>
                    {balanceHidden ? '금액 숨김' : won(total)}
                  </span>
                </div>
                <ul className="space-y-2.5">
                  {accounts.map((account) => (
                    <AccountListCard key={account.number} account={account} balanceHidden={balanceHidden} easy={easy} notify={notify} />
                  ))}
                </ul>
              </section>
            ))}
          </>
        )}
      </div>
    </ScreenLayout>
  )
}
