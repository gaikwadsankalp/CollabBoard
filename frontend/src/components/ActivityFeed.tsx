import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { collaboration, type Activity } from '../api/collaboration'
import { projectError } from '../api/projects'
import { Pager } from '../pages/ProjectList'
import { Avatar } from './Icons'

const labels: Record<string, string> = {
  TASK_CREATED: 'created', TASK_UPDATED: 'edited', TASK_MOVED: 'moved', TASK_DELETED: 'deleted',
  STATUS_CHANGED: 'changed the status of', PRIORITY_CHANGED: 'changed the priority of',
  ASSIGNEE_CHANGED: 'changed the assignee of', DUE_DATE_CHANGED: 'changed the due date of', COMMENT_ADDED: 'commented on',
}

function value(text: string | null, action: string) {
  if (text === null) return 'None'
  if (action === 'TASK_MOVED' || action === 'TASK_UPDATED') {
    try {
      const data = JSON.parse(text)
      return action === 'TASK_MOVED' ? data.status + ' (position ' + data.position + ')' :
        [data.title, data.description].filter(Boolean).join(' · ')
    } catch { return text }
  }
  return text
}

export function ActivityFeed({ entries }: { entries: Activity[] }) {
  if (!entries.length) return <p className="text-sm text-[#737373] m-0">No activity yet.</p>
  return (
    <ol className="activity-feed">
      {entries.map(e => (
        <li key={e.id}>
          <Avatar name={e.actorName} size="sm" />
          <div className="activity-body">
            <span className="activity-summary">
              <strong className="font-medium">{e.actorName}</strong> {labels[e.action] ?? e.action} <span className="font-medium">{e.taskTitle}</span>
            </span>
            {!['COMMENT_ADDED', 'TASK_CREATED', 'TASK_DELETED'].includes(e.action) && (
              <p className="activity-change">{value(e.oldValue, e.action)} → {value(e.newValue, e.action)}</p>
            )}
            <time dateTime={e.createdAt}>{new Date(e.createdAt).toLocaleString()}</time>
          </div>
        </li>
      ))}
    </ol>
  )
}

export function ProjectActivity({ project }: { project: string }) {
  const [page, setPage] = useState(0)
  const result = useQuery({ queryKey: ['activity', project, page], queryFn: () => collaboration.activity(project, page) })
  return (
    <section aria-label="Project activity" className="org-card mt-4">
      <h2>Project activity</h2>
      {result.isPending ? <p className="loading" role="status">Loading activity…</p> : result.isError ? <p role="alert">{projectError(result.error)}</p> :
        <><ActivityFeed entries={result.data.content} /><Pager page={page} pages={result.data.totalPages} change={setPage} /></>}
    </section>
  )
}
