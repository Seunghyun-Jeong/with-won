import { createContext, useContext } from 'react'

export type ScreenId =
  | 'home'
  | 'login'
  | 'signup'
  | 'findId'
  | 'resetPassword'
  | 'allAccounts'
  | 'menu'
  | 'responseCenter'
  | 'reliefSubmission'
  | 'applicationStart'
  | 'applicationEligibility'
  | 'submissionHistory'
  | 'notifications'
  | 'applicationExamples'
  | 'apply'
  | 'complete'
  | 'detail'
  | 'requests'
  | 'supplement'
  | 'supplemented'
  | 'result'
  | 'refund'
  | 'compensation'
  | 'submitted'
  | 'form'
  | 'fixed'
  | 'document'
  | 'additional'
  | 'additionalForm'
  | 'additionalReview'
  | 'additionalComplete'
  | 'profile'
  | 'editProfile'

export type ModalId =
  | ''
  | 'resumeDraft'
  | 'exit'
  | 'logout'
  | 'official'
  | 'prepare'
  | 'privacy'
  | 'ai'
  | 'pledge'
  | 'previous'

export const NavigationContext = createContext<{
  go: (screen: ScreenId) => void
  back: () => void
  setModal: (modal: ModalId) => void
} | null>(null)

export function useNavigation() {
  const navigation = useContext(NavigationContext)
  if (!navigation) throw new Error('Screen navigation requires NavigationContext')
  return navigation
}
