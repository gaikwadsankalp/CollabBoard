import { useState } from 'react'
import { projectError, projects } from '../api/projects'
import type { Project } from '../types/project'

import { Modal as FormDialog, ValidatedForm } from './Interface'
export { FormDialog }

export function ProjectForm({ org, project, saved, close }: {
  org: string; project?: Project; saved: (p: Project) => void; close: () => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  return (
    <FormDialog title={project ? 'Edit project' : 'Create project'} close={() => { if (!busy) close() }}>
      <ValidatedForm className="grid gap-4" onSubmit={async event => {
        event.preventDefault()
        const data = new FormData(event.currentTarget)
        const input = { name: String(data.get('name')), description: String(data.get('description')) || null }
        if (!input.name.trim()) { setError('Enter a project name.'); return }
        setBusy(true); setError('')
        try { saved(project ? await projects.update(project.id, input) : await projects.create(org, input)) }
        catch (err) { setError(projectError(err)) } finally { setBusy(false) }
      }}>
        <label>Project name<input name="name" required maxLength={100} defaultValue={project?.name} autoFocus /></label>
        <label>Description<textarea name="description" defaultValue={project?.description ?? ''} /></label>
        {error && <p role="alert" className="alert-banner m-0">{error}</p>}
        <div className="actions justify-end pt-2 border-t border-[#EFEFEF]">
          <button type="button" className="secondary" disabled={busy} onClick={close}>Cancel</button>
          <button disabled={busy}>Save project</button>
        </div>
      </ValidatedForm>
    </FormDialog>
  )
}
