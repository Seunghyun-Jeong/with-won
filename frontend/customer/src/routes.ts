type AppEntry = { screen: 'home' | 'login' | 'submissionHistory'; incidentId?: number }
export type CustomerEntry = AppEntry | { screen: 'notFound' }

type CustomerRoute = { path: string; screen: CustomerEntry['screen'] }
  | { path: string; children: readonly CustomerRoute[] }

const catchAll = { path: '*', screen: 'notFound' } as const

const incidentRoutes = [
  { path: '', screen: 'submissionHistory' },
  { path: ':id', screen: 'submissionHistory' },
  catchAll,
] as const satisfies readonly CustomerRoute[]

const customerRoutes = [
  { path: '', screen: 'home' },
  { path: 'login', screen: 'login' },
  { path: 'incidents', children: incidentRoutes },
  { path: 'customer', children: [
    { path: '', screen: 'home' },
    { path: 'incidents', children: incidentRoutes },
    catchAll,
  ] },
  catchAll,
] as const satisfies readonly CustomerRoute[]

function matchRoute(routes: readonly CustomerRoute[], segments: readonly string[]): CustomerEntry {
  const [current = '', ...rest] = segments
  for (const route of routes) {
    if (route.path === '*') return { screen: 'notFound' }
    if (route.path === ':id' && current && !rest.length && /^[0-9]+$/.test(current)) {
      const incidentId = Number(current)
      if (Number.isSafeInteger(incidentId) && incidentId > 0) return { screen: 'submissionHistory', incidentId }
    }
    if (route.path !== current) continue
    if ('children' in route) return matchRoute(route.children, rest)
    if (!rest.length) return { screen: route.screen }
  }
  return { screen: 'notFound' }
}

export function resolveCustomerRoute(pathname: string, baseUrl = '/'): CustomerEntry {
  const base = new URL(baseUrl, 'https://withwon.invalid').pathname.replace(/\/$/, '')
  if (pathname !== base && !pathname.startsWith(`${base}/`)) return { screen: 'notFound' }
  const path = pathname.slice(base.length).replace(/^\/|\/$/g, '')
  return matchRoute(customerRoutes, path ? path.split('/') : [])
}
