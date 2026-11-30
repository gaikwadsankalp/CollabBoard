import { Component, useEffect, useId, useLayoutEffect, useRef, useState, type FormHTMLAttributes, type ReactNode } from 'react'

export function Modal({ title, close, children, drawer = false, className }: {
  title: string; close: () => void; children: ReactNode; drawer?: boolean; className?: string
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useLayoutEffect(() => {
    const dialog = ref.current!
    const path = window.location.pathname
    const trigger = document.activeElement
    if (!dialog.open) dialog.showModal()
    return () => {
      if (dialog.isConnected && dialog.open && typeof dialog.close === 'function') dialog.close()
      if (window.location.pathname === path && trigger instanceof HTMLElement && trigger.isConnected) {
        trigger.focus()
        window.setTimeout(() => {
          if (window.location.pathname === path && trigger.isConnected
            && (!document.activeElement || document.activeElement === document.body)) {
            trigger.focus()
          }
        }, 0)
      }
    }
  }, [])
  return <dialog ref={ref} className={[drawer ? 'drawer' : 'form-dialog', className].filter(Boolean).join(' ')} aria-label={title}
    onCancel={e => { e.preventDefault(); close() }}>
    <h2>{title}</h2>{children}
  </dialog>
}

export function Feedback({ message, error }: { message?: string; error?: string }) {
  const [dismissed, dismiss] = useState(false)
  useEffect(() => dismiss(false), [message, error])
  if (dismissed || !(error || message)) return null
  return <div className={'toast' + (error ? ' failure' : '')}><span role={error ? 'alert' : 'status'}>{error || message}</span>
    <button type="button" aria-label="Dismiss message" onClick={() => dismiss(true)}>×</button></div>
}

export class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false }
  static getDerivedStateFromError() { return { failed: true } }
  render() {
    if (!this.state.failed) return this.props.children
    return <main className="public-card"><h1>Unable to display this page</h1>
      <p role="alert">Something went wrong while displaying this view.</p><a href="/">Return to workspace</a></main>
  }
}

export function ValidatedForm({ children, ...props }: FormHTMLAttributes<HTMLFormElement>) {
  const id = useId()
  const [invalid, setInvalid] = useState<Element | null>(null)
  const [message, setMessage] = useState('')
  useEffect(() => {
    if (!invalid) return
    const hint = invalid.getAttribute('aria-describedby')
    invalid.setAttribute('aria-describedby', [hint, id].filter(Boolean).join(' '))
    invalid.setAttribute('aria-invalid', 'true')
    return () => {
      if (hint) invalid.setAttribute('aria-describedby', hint)
      else invalid.removeAttribute('aria-describedby')
      invalid.removeAttribute('aria-invalid')
    }
  }, [invalid, id])
  return <form {...props} onInvalid={e => {
    const field = e.target
    const firstInvalid = Array.from(e.currentTarget.elements).find(control =>
      (control instanceof HTMLInputElement || control instanceof HTMLTextAreaElement || control instanceof HTMLSelectElement)
      && control.willValidate && !control.validity.valid)
    if (field !== firstInvalid) return
    if (field instanceof HTMLInputElement || field instanceof HTMLTextAreaElement || field instanceof HTMLSelectElement) {
      setInvalid(field)
      setMessage(field.validationMessage)
    }
  }} onInput={e => { if (invalid === e.target) { setInvalid(null); setMessage('') } }}>
    {children}{message && <p id={id} className="field-error" role="alert">{message}</p>}
  </form>
}
