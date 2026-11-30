import { Feedback, ValidatedForm } from './Interface'
import { useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { collaboration } from '../api/collaboration'
import { projectError } from '../api/projects'
import { ActivityFeed } from './ActivityFeed'
import { Avatar } from './Icons'
import type { Task } from '../types/project'

export function TaskDiscussion({ task, user, manager }: { task: Task; user: string; manager: boolean }) {
  const client = useQueryClient()
  const comments = useQuery({ queryKey: ['comments', task.id], queryFn: () => collaboration.comments(task.id) })
  const history = useQuery({ queryKey: ['history', task.id], queryFn: () => collaboration.history(task.id) })
  const [draft, setDraft] = useState('')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function add(event: FormEvent) {
    event.preventDefault()
    if (!draft.trim() || busy) return
    setError(''); setMessage(''); setBusy(true)
    try {
      await collaboration.add(task.id, draft)
      setDraft(''); setMessage('Comment posted.')
      await Promise.all([['comments', task.id], ['history', task.id], ['activity', task.projectId], ['dashboard', task.organizationId]]
        .map(queryKey => client.invalidateQueries({ queryKey })))
    } catch (err) { setError(projectError(err)) } finally { setBusy(false) }
  }
  async function remove(id: string) {
    if (!window.confirm('Delete this comment?')) return
    setError(''); setMessage(''); setBusy(true)
    try {
      await collaboration.remove(id)
      setMessage('Comment deleted.')
      await client.invalidateQueries({ queryKey: ['comments', task.id] })
    } catch (err) { setError(projectError(err)) } finally { setBusy(false) }
  }
  return (
    <>
      <section aria-label="Comments">
        <h3>Comments{comments.data ? ` (${comments.data.length})` : ''}</h3>
        {comments.isPending ? (
          <p className="loading" role="status">Loading comments…</p>
        ) : comments.isError ? (
          <p role="alert">{projectError(comments.error)}</p>
        ) : comments.data.length ? (
          <ol>
            {comments.data.map(c => (
              <li key={c.id}>
                <div className="comment-header">
                  <Avatar name={c.authorName} size="xs" />
                  <b className="text-xs font-semibold text-[#171717]">{c.authorName}</b>
                  <time dateTime={c.createdAt}>{new Date(c.createdAt).toLocaleString()}</time>
                </div>
                <p className="comment-content">{c.content}</p>
                {(manager || user === c.authorId) && (
                  <button className="ghost text-xs" disabled={busy} onClick={() => remove(c.id)}>Delete comment</button>
                )}
              </li>
            ))}
          </ol>
        ) : (
          <p className="text-sm text-[#737373] mb-3">No comments yet.</p>
        )}
        <ValidatedForm className="grid gap-3 mt-3" onSubmit={add}>
          <label>New comment<textarea maxLength={5000} required value={draft} onChange={e => setDraft(e.target.value)} /></label>
          <div>
            <button disabled={busy || !draft.trim()}>Post comment</button>
          </div>
        </ValidatedForm>
        <Feedback message={message} error={error} />
      </section>

      <section aria-label="Task history">
        <h3>Task history</h3>
        {history.isPending ? (
          <p className="loading" role="status">Loading history…</p>
        ) : history.isError ? (
          <p role="alert">{projectError(history.error)}</p>
        ) : (
          <ActivityFeed entries={history.data} />
        )}
      </section>
    </>
  )
}
