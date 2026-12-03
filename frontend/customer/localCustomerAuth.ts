import { randomUUID } from 'node:crypto'
import type { IncomingMessage, ServerResponse } from 'node:http'
import type { Plugin } from 'vite'

const loginId = 'withwon'
const profile = { name: '김우리', loginId }
const userId = -1
const role = 'CUSTOMER'
const expiresIn = 3600
const bodyLimit = 4096

function respond(res: ServerResponse, status: number, data?: object) {
  res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' })
  res.end(data && JSON.stringify(data))
}

async function readCredentials(req: IncomingMessage): Promise<{ loginId?: unknown; password?: unknown } | null> {
  let body = ''
  req.setEncoding('utf8')
  for await (const chunk of req) {
    body += chunk
    if (body.length > bodyLimit) return null
  }
  try {
    return JSON.parse(body)
  } catch {
    return null
  }
}

export function localCustomerAuth(password: string): Plugin {
  const sessions = new Map<string, number>()

  return {
    name: 'withwon-local-customer-auth',
    apply: 'serve',
    configureServer(server) {
      server.middlewares.use('/__withwon_local_auth', async (req, res, next) => {
        const host = req.headers.host ?? ''
        const isLocalHost = /^(localhost|127\.0\.0\.1|\[::1\])(?::\d+)?$/i.test(host)
        const localAddresses = ['127.0.0.1', '::1', '::ffff:127.0.0.1']
        if (!isLocalHost || !localAddresses.includes(req.socket.remoteAddress ?? '')) {
          respond(res, 404)
          return
        }

        if (req.method === 'POST' && req.url === '/customer/login') {
          try {
            const credentials = await readCredentials(req)
            if (credentials?.loginId !== loginId || credentials.password !== password) {
              respond(res, 401)
              return
            }
            const now = Date.now()
            for (const [token, expiresAt] of sessions) {
              if (expiresAt <= now) sessions.delete(token)
            }
            const accessToken = `local-demo.${randomUUID()}`
            sessions.set(accessToken, now + expiresIn * 1000)
            respond(res, 200, { accessToken, expiresIn, userId, role })
          } catch (error) {
            next(error)
          }
          return
        }

        const accessToken = /^Bearer (.+)$/.exec(req.headers.authorization ?? '')?.[1] ?? ''
        if (req.method === 'POST' && req.url === '/logout') {
          sessions.delete(accessToken)
          respond(res, 204)
          return
        }
        if (req.method === 'GET' && req.url === '/session') {
          const expiresAt = sessions.get(accessToken)
          if (!expiresAt || expiresAt <= Date.now()) {
            sessions.delete(accessToken)
            respond(res, 401)
            return
          }
          respond(res, 200, { userId, role, profile, idleExpiresAt: new Date(expiresAt).toISOString().slice(0, -1) })
          return
        }
        respond(res, 404)
      })
    },
  }
}
