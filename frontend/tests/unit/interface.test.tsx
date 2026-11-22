// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { ErrorBoundary, Feedback, ValidatedForm } from '../../src/components/Interface'

afterEach(() => { cleanup(); vi.restoreAllMocks() })

test('invalid input keeps its existing hint and exposes its validation error until edited', () => {
  render(<ValidatedForm><label>Email<input type="email" required aria-describedby="hint" /></label>
    <p id="hint">Use your work address.</p><button>Continue</button></ValidatedForm>)
  fireEvent.click(screen.getByRole('button'))
  const input = screen.getByLabelText('Email')
  expect(input.getAttribute('aria-invalid')).toBe('true')
  expect(input.getAttribute('aria-describedby')).toBe('hint ' + screen.getByRole('alert').id)
  fireEvent.input(input, { target: { value: 'user@example.test' } })
  expect(input.getAttribute('aria-describedby')).toBe('hint')
  expect(screen.queryByRole('alert')).toBeNull()
})

test('a dismissed success can be followed by an announced error', () => {
  const view = render(<Feedback message="Saved." />)
  expect(screen.getByRole('status').textContent).toBe('Saved.')
  fireEvent.click(screen.getByRole('button', { name: 'Dismiss message' }))
  expect(screen.queryByRole('status')).toBeNull()
  view.rerender(<Feedback error="Try again." />)
  expect(screen.getByRole('alert').textContent).toBe('Try again.')
})

test('a render failure gives the user a recovery link without exposing exception details', () => {
  vi.spyOn(console, 'error').mockImplementation(() => undefined)
  function Broken(): never { throw new Error('Internal details') }
  render(<ErrorBoundary><Broken /></ErrorBoundary>)
  expect(screen.getByRole('alert').textContent).toContain('displaying')
  expect(screen.getByRole('link').getAttribute('href')).toBe('/')
  expect(screen.queryByText('Internal details')).toBeNull()
})
