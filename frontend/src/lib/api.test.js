import assert from 'node:assert/strict'
import { afterEach, test } from 'node:test'
import {
  ApiError,
  api,
  criarContestacao,
  idValido,
  listarUnidades,
  minhasNotificacoes,
  obterContestacaoPorNotificacao,
  obterNotificacao,
} from './api.js'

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

test('idValido accepts 1-18 digit ids only', () => {
  assert.equal(idValido('12'), true)
  assert.equal(idValido('9'.repeat(18)), true)
  for (const bad of ['abc', '', '1.5', '-1', ' 1', '9'.repeat(19), null, undefined]) {
    assert.equal(idValido(bad), false, `expected invalid: ${bad}`)
  }
})

test('obterContestacaoPorNotificacao turns a 404 into null (no dispute)', async () => {
  stub(json({ status: 404 }, 404))
  assert.equal(await obterContestacaoPorNotificacao(7), null)
})

test('obterContestacaoPorNotificacao returns the dispute object on 200', async () => {
  stub(json({ id: 3, status: 'ACEITA' }))
  assert.deepEqual(await obterContestacaoPorNotificacao(7), { id: 3, status: 'ACEITA' })
})

test('obterContestacaoPorNotificacao rejects a 500 with the real status', async () => {
  stub(json({ status: 500 }, 500))
  await assert.rejects(
    obterContestacaoPorNotificacao(7),
    (err) => err instanceof ApiError && err.status === 500,
  )
})

test('obterContestacaoPorNotificacao rejects a 200 array as a broken contract', async () => {
  stub(json([]))
  await assert.rejects(obterContestacaoPorNotificacao(7), (err) => err instanceof ApiError)
})

test('obterContestacaoPorNotificacao propagates an AbortError unchanged', async () => {
  const abort = Object.assign(new Error('aborted'), { name: 'AbortError' })
  globalThis.fetch = async () => {
    throw abort
  }
  await assert.rejects(obterContestacaoPorNotificacao(7), (err) => err === abort)
})

test('obterNotificacao rejects a 200 string body with an ApiError', async () => {
  stub(json('x'))
  await assert.rejects(obterNotificacao(7), (err) => err instanceof ApiError)
})

test('criarContestacao POSTs {notificacaoId, texto} as JSON to /api/contestacoes', async () => {
  const calls = []
  globalThis.fetch = async (url, init) => {
    calls.push({ url, method: init.method, body: init.body })
    return json({ id: 1 }, 201)
  }
  await criarContestacao({ notificacaoId: 5, texto: 'abc' })
  assert.equal(calls.length, 1)
  assert.equal(calls[0].url, '/api/contestacoes')
  assert.equal(calls[0].method, 'POST')
  assert.deepEqual(JSON.parse(calls[0].body), { notificacaoId: 5, texto: 'abc' })
})
