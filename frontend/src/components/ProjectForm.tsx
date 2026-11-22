import { useEffect, useRef, useState, type ReactNode } from 'react'
import { projectError, projects } from '../api/projects'
import type { Project } from '../types/project'

export function FormDialog({ title, close, children }: { title: string; close: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => { dialog.current?.showModal() }, [])
  return <dialog ref={dialog} aria-label={title} onCancel={event => { event.preventDefault(); close() }}>
    <h2>{title}</h2>{children}
  </dialog>
}

export function ProjectForm({ org, project, saved, close }: {
  org: string; project?: Project; saved: (p: Project) => void; close: () => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  return <FormDialog title={project ? 'Edit project' : 'Create project'} close={() => { if (!busy) close() }}>
    <form onSubmit={async event => {
      event.preventDefault()
      const data = new FormData(event.currentTarget)
      const input = { name: String(data.get('name')), description: String(data.get('description')) || null }
      if (!input.name.trim()) { setError('Enter a project name.'); return }
      setBusy(true); setError('')
      try { saved(project ? await projects.update(project.id, input) : await projects.create(org, input)) }
      catch (err) { setError(projectError(err)) } finally { setBusy(false) }
    }}><label>Project name<input name="name" required maxLength={100} defaultValue={project?.name} autoFocus /></label>
      <label>Description<textarea name="description" defaultValue={project?.description ?? ''} /></label>
      {error && <p role="alert">{error}</p>}
      <div className="actions"><button disabled={busy}>Save project</button>
        <button type="button" className="secondary" disabled={busy} onClick={close}>Cancel</button></div>
    </form>
  </FormDialog>
}
