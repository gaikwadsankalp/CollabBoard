import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { collaboration, type Activity } from '../api/collaboration'
import { projectError } from '../api/projects'
import { Pager } from '../pages/ProjectList'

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
  if (!entries.length) return <p>No activity yet.</p>
  return <ol className="activity-feed">{entries.map(e => <li key={e.id}>
    <span>{e.actorName} {labels[e.action] ?? e.action} {e.taskTitle}</span>
    <time dateTime={e.createdAt}>{new Date(e.createdAt).toLocaleString()}</time>
    {!['COMMENT_ADDED', 'TASK_CREATED', 'TASK_DELETED'].includes(e.action) &&
      <p>{value(e.oldValue, e.action)} → {value(e.newValue, e.action)}</p>}
  </li>)}</ol>
}

export function ProjectActivity({ project }: { project: string }) {
  const [page, setPage] = useState(0)
  const result = useQuery({ queryKey: ['activity', project, page], queryFn: () => collaboration.activity(project, page) })
  return <section aria-label="Project activity"><h2>Project activity</h2>
    {result.isPending ? <p className="loading" role="status">Loading activity…</p> : result.isError ? <p role="alert">{projectError(result.error)}</p> :
      <><ActivityFeed entries={result.data.content} /><Pager page={page} pages={result.data.totalPages} change={setPage} /></>}
  </section>
}
