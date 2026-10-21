import test from 'node:test'
import assert from 'node:assert/strict'
import { AxiosError } from 'axios'
import { message } from '../src/lib/apiError.ts'

function responseError(status, data) {
  return new AxiosError('Request failed', 'ERR_BAD_RESPONSE', undefined, undefined, {
    status, data, headers: {}, config: {}, statusText: '',
  })
}

test('network failures are not presented as invalid credentials', () => {
  assert.match(message(new AxiosError('Network Error', 'ERR_NETWORK')), /Unable to reach the API/)
})

test('provider failures and HTML error pages are not exposed as raw content', () => {
  assert.match(message(responseError(503, '<html>upstream error</html>')), /temporarily unavailable/)
  assert.doesNotMatch(message(responseError(500, '<html>stack trace</html>')), /html|stack trace/)
})

test('intentional authentication errors retain the backend message', () => {
  assert.equal(message(responseError(401, { code: 'INVALID_CREDENTIALS', message: 'Invalid email or password' })), 'Invalid email or password')
})
