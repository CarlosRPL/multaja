import assert from 'node:assert/strict'
import { afterEach, test } from 'node:test'
import { ApiError, api, listarUnidades, minhasNotificacoes } from './api.js'

const realFetch = globalThis.fetch
globalThis.localStorage = { getItem: () => null, removeItem: () => {}, setItem: () => {} }
afterEach(() => {
  globalThis.fetch = realFetch
})

const stub = (res) => {
  globalThis.fetch = async () => res
}
const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

test('a 2xx with a non-JSON body (proxy HTML) is an ApiError, never a null success', async () => {
  stub(new Response('<html>bad gateway page</html>', { status: 200 }))
  await assert.rejects(api('/x'), (err) => err instanceof ApiError && err.status === 200)
})

test('a 204 is still a legitimate empty success', async () => {
  stub(new Response(null, { status: 204 }))
  assert.equal(await api('/x'), null)
})

test('an error status with an unparsable body keeps the real status', async () => {
  stub(new Response('nope', { status: 503 }))
  await assert.rejects(api('/x'), (err) => err instanceof ApiError && err.status === 503 && err.body === null)
})

test('list helpers reject a 2xx that is not a JSON array instead of faking an empty list', async () => {
  for (const body of [null, {}, 'text', { content: [] }]) {
    stub(json(body))
    await assert.rejects(minhasNotificacoes(), (err) => err instanceof ApiError)
    await assert.rejects(listarUnidades(), (err) => err instanceof ApiError)
  }
})

test('list helpers still return a genuine empty array', async () => {
  stub(json([]))
  assert.deepEqual(await minhasNotificacoes(), [])
})

test('an abort while the body is being read is rethrown, not turned into a result', async () => {
  const abort = Object.assign(new Error('aborted'), { name: 'AbortError' })
  stub({ status: 200, ok: true, json: async () => Promise.reject(abort) })
  await assert.rejects(api('/x'), (err) => err.name === 'AbortError')
})
