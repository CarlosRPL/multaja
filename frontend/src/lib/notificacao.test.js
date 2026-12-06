import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  STATUS_OPTIONS,
  formatDate,
  formatDateTime,
  statusLabel,
  todayFortaleza,
} from './notificacao.js'

test('formatDate splits yyyy-MM-dd into dd/MM/yyyy without Date parsing', () => {
  assert.equal(formatDate('2026-12-06'), '06/12/2026')
  assert.equal(formatDate('2026-01-31'), '31/01/2026')
})

test('formatDateTime renders the instant in America/Fortaleza as dd/MM/yyyy HH:mm', () => {
  assert.equal(formatDateTime('2026-12-07T02:30:00.123456Z'), '06/12/2026 23:30')
  assert.equal(formatDateTime('2026-12-06T17:30:00Z'), '06/12/2026 14:30')
})

test('statusLabel maps the 3 codes and returns unknown codes unchanged', () => {
  assert.equal(statusLabel('PENDENTE'), 'Pendente')
  assert.equal(statusLabel('CONTESTADA'), 'Contestada')
  assert.equal(statusLabel('ENCERRADA'), 'Encerrada')
  assert.equal(statusLabel('XYZ'), 'XYZ')
})

test('STATUS_OPTIONS lists Todos first, then the 3 statuses', () => {
  assert.deepEqual(STATUS_OPTIONS, [
    ['', 'Todos'],
    ['PENDENTE', 'Pendente'],
    ['CONTESTADA', 'Contestada'],
    ['ENCERRADA', 'Encerrada'],
  ])
})

test('todayFortaleza is a yyyy-MM-dd string matching the Fortaleza calendar day', () => {
  const today = todayFortaleza()
  assert.match(today, /^\d{4}-\d{2}-\d{2}$/)
  assert.equal(today, new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Fortaleza' }).format(new Date()))
})
