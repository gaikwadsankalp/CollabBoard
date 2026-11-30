import { ValidatedForm } from './Interface'
import { useState, type ReactNode } from 'react'
import { FormDialog } from './ProjectForm'
import { priorities, statuses, columnNames, type TaskInput, type Task, type Priority, type Status } from '../types/project'
import type { Member } from '../types/organization'
import { conflictingTask, projectError, projects } from '../api/projects'

export function TaskForm({ project, task, status, members, close, saved, children }: {
  project: string; task?: Task; status: Status; members: Member[]; close: () => void; saved: () => void; children?: ReactNode
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [base, setBase] = useState(task)
  const [conflict, setConflict] = useState<{ server: Task; draft: TaskInput }>()
  const labels = { title: 'Title', description: 'Description', status: 'Status', priority: 'Priority', assigneeId: 'Assignee', dueDate: 'Due date' }
  const fields = Object.keys(labels) as (keyof TaskInput)[]
  function display(key: keyof TaskInput, value: string | null) {
    if (key === 'assigneeId') return members.find(m => m.userId === value)?.name ?? value ?? 'Unassigned'
    if (key === 'status') return columnNames[value as Status]
    return value ?? '—'
  }
  async function save(input: TaskInput, version = base?.version) {
    setBusy(true); setError('')
    try {
      if (base && version !== undefined) {
        const changes = Object.fromEntries(fields.filter(k => input[k] !== base[k]).map(k => [k, input[k]]))
        if (Object.keys(changes).length) await projects.editTask(base.id, { ...changes, version })
      } else await projects.newTask(project, input)
      saved()
    } catch (err) {
      const server = conflictingTask(err)
      if (server) setConflict({ server, draft: input })
      else setError(projectError(err))
    } finally { setBusy(false) }
  }
  async function useLatest() {
    if (!base) return
    setBusy(true); setError('')
    try { setBase(await projects.task(base.id)); setConflict(undefined) }
    catch (err) { setError(projectError(err)) } finally { setBusy(false) }
  }
  return (
    <FormDialog title={task ? 'Edit task' : 'Create task'} className="task-dialog" close={() => { if (!busy) close() }}>
      {conflict ? (
        <section aria-label="Resolve task conflict" className="conflict-panel">
          <p role="alert" className="alert-banner m-0">This task changed while you were editing.</p>
          <div className="overflow-x-auto border border-[#E5E5E5] rounded-md">
            <table>
              <thead>
                <tr><th>Field</th><th>Your draft</th><th>Current task</th></tr>
              </thead>
              <tbody>
                {fields.map(k => (
                  <tr key={k}>
                    <th>{labels[k]}</th>
                    <td>{display(k, conflict.draft[k])}</td>
                    <td>{display(k, conflict.server[k])}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {error && <p role="alert" className="alert-banner m-0">{error}</p>}
          <div className="actions justify-end pt-2 border-t border-[#EFEFEF]">
            <button type="button" className="secondary" disabled={busy} onClick={close}>Cancel</button>
            <button type="button" className="secondary" disabled={busy} onClick={useLatest}>Use theirs</button>
            <button type="button" disabled={busy} onClick={() => save(conflict.draft, conflict.server.version)}>Keep mine</button>
          </div>
        </section>
      ) : (
        <ValidatedForm key={base?.version} onSubmit={async e => {
          e.preventDefault()
          const formFields = new FormData(e.currentTarget)
          const text = (key: string) => String(formFields.get(key) ?? '')
          const input = { title: text('title'), description: text('description') || null, status: text('status') as Status,
            priority: text('priority') as Priority, assigneeId: text('assigneeId') || null, dueDate: text('dueDate') || null }
          if (!input.title.trim()) { setError('Enter a task title.'); return }
          await save(input)
        }}>
          <div className="task-detail-grid">
            <div className="task-detail-main">
              <label>
                Title
                <input name="title" className="text-base font-medium" defaultValue={base?.title} required maxLength={200} autoFocus />
              </label>
              <label>
                Description
                <textarea name="description" className="min-h-[7.5rem]" defaultValue={base?.description ?? ''} maxLength={10000} />
              </label>
              {error && <p role="alert" className="alert-banner m-0">{error}</p>}
            </div>
            <div className="task-detail-sidebar">
              <label>
                Status
                <select name="status" defaultValue={base?.status ?? status}>
                  {statuses.map(s => <option key={s} value={s}>{columnNames[s]}</option>)}
                </select>
              </label>
              <label>
                Priority
                <select name="priority" defaultValue={base?.priority ?? 'MEDIUM'}>
                  {priorities.map(p => <option key={p}>{p}</option>)}
                </select>
              </label>
              <label>
                Assignee
                <select name="assigneeId" defaultValue={base?.assigneeId ?? ''}>
                  <option value="">Unassigned</option>
                  {members.map(m => <option key={m.userId} value={m.userId}>{m.name} ({m.email})</option>)}
                </select>
              </label>
              <label>
                Due date
                <input type="date" name="dueDate" defaultValue={base?.dueDate ?? ''} />
              </label>
              <div className="actions justify-end pt-3 mt-1 border-t border-[#EFEFEF]">
                <button type="button" className="secondary" disabled={busy} onClick={close}>Cancel</button>
                <button disabled={busy}>{busy ? 'Saving…' : 'Save task'}</button>
              </div>
            </div>
          </div>
        </ValidatedForm>
      )}
      {!conflict && children && <div className="task-discussion-panel">{children}</div>}
    </FormDialog>
  )
}
