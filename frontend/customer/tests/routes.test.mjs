import assert from 'node:assert/strict'
import test from 'node:test'
import { resolveCustomerRoute } from '../src/routes.ts'

test('the customer router only matches full paths and valid incident IDs', () => {
  assert.deepEqual(resolveCustomerRoute('/'), { screen: 'home' })
  assert.deepEqual(resolveCustomerRoute('/login'), { screen: 'login' })
  assert.deepEqual(resolveCustomerRoute('/customer'), { screen: 'home' })
  assert.deepEqual(resolveCustomerRoute('/customer/incidents'), { screen: 'submissionHistory' })
  assert.deepEqual(resolveCustomerRoute('/incidents/42'), { screen: 'submissionHistory', incidentId: 42 })
  assert.deepEqual(resolveCustomerRoute('/app/customer/incidents/42', '/app/'), { screen: 'submissionHistory', incidentId: 42 })

  for (const path of ['/asdfqwer', '/customer/xyz', '/login123', '/customer/incidentsabc',
    '/incidents/abc', '/incidents/0', '/incidents/9007199254740992', '/customer/incidents/42/extra', '/%3Csvg%3E']) {
    assert.deepEqual(resolveCustomerRoute(path), { screen: 'notFound' }, path)
  }
})
