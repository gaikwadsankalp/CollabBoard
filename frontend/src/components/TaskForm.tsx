import { useState } from 'react'
import { FormDialog } from './ProjectForm'
import { priorities, statuses, columnNames, type Task, type Priority, type Status } from '../types/project'
import type { Member } from '../types/organization'
import { projectError, projects } from '../api/projects'

export function TaskForm({ project, task, status, members, close, saved }: {
  project: string; task?: Task; status: Status; members: Member[]; close: () => void; saved: () => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  return <FormDialog title={task ? 'Edit task' : 'Create task'} close={() => { if (!busy) close() }}>
    <form onSubmit={async e => {
      e.preventDefault()
      const fields = new FormData(e.currentTarget)
      const text = (key: string) => String(fields.get(key) ?? '')
      const input = { title: text('title'), description: text('description') || null, status: text('status') as Status,
        priority: text('priority') as Priority, assigneeId: text('assigneeId') || null, dueDate: text('dueDate') || null }
      if (!input.title.trim()) { setError('Enter a task title.'); return }
      setBusy(true); setError('')
      try { if (task) await projects.editTask(task.id, input); else await projects.newTask(project, input); saved() }
      catch (err) { setError(projectError(err)) } finally { setBusy(false) }
    }}>
      <label>Title<input name="title" defaultValue={task?.title} required maxLength={200} autoFocus /></label>
      <label>Description<textarea name="description" defaultValue={task?.description ?? ''} maxLength={10000} /></label>
      <label>Status<select name="status" defaultValue={task?.status ?? status}>{statuses.map(s => <option key={s} value={s}>{columnNames[s]}</option>)}</select></label>
      <label>Priority<select name="priority" defaultValue={task?.priority ?? 'MEDIUM'}>{priorities.map(p => <option key={p}>{p}</option>)}</select></label>
      <label>Assignee<select name="assigneeId" defaultValue={task?.assigneeId ?? ''}><option value="">Unassigned</option>
        {members.map(m => <option key={m.userId} value={m.userId}>{m.name} ({m.email})</option>)}</select></label>
      <label>Due date<input type="date" name="dueDate" defaultValue={task?.dueDate ?? ''} /></label>
      {error && <p role="alert">{error}</p>}<div className="actions"><button disabled={busy}>Save task</button>
        <button type="button" className="secondary" disabled={busy} onClick={close}>Cancel</button></div>
    </form>
  </FormDialog>
}
