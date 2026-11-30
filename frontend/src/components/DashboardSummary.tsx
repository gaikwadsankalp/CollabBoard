import { ActivityFeed } from './ActivityFeed'
import { PriorityBadge, StatusDot } from './Icons'
import type { Activity } from '../api/collaboration'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { api } from '../api/auth'
import { columnNames, priorities, statuses, type Task, type Priority, type Status } from '../types/project'
import { organizationError } from '../api/organizations'

interface Dashboard {
  statistics: { byStatus: Record<Status, number>; byPriority: Record<Priority, number>; overdue: number }
  recentActivity: Activity[]
  myTasks: Task[]
}

export function DashboardSummary({ org, user }: { org: string; user: string }) {
  const result = useQuery({
    queryKey: ['dashboard', org, user],
    queryFn: async () => (await api.get<Dashboard>('/organizations/' + org + '/dashboard')).data,
  })
  if (result.isPending) return <p className="loading" role="status">Loading task statistics…</p>
  if (result.isError) return <p role="alert">{organizationError(result.error)}</p>
  const { statistics, myTasks } = result.data
  return (
    <section aria-label="Task overview">
      <h2 className="sr-only">Task overview</h2>
      <dl className="dashboard-counts">
        {statuses.map(status => (
          <div key={status}>
            <dt>{columnNames[status]}</dt>
            <dd>{statistics.byStatus[status]}</dd>
          </div>
        ))}
        <div>
          <dt>Overdue</dt>
          <dd>{statistics.overdue}</dd>
        </div>
        <div>
          <dt>Assigned to me</dt>
          <dd>{myTasks.length}</dd>
        </div>
      </dl>

      <div className="priority-strip">
        <h3 className="priority-strip-label">By priority</h3>
        <dl>
          {priorities.map(p => (
            <div key={p}>
              <dt>
                <span className={`priority-dot priority-${p.toLowerCase()}-dot`} style={{
                  background: p === 'LOW' ? '#3B82F6' : p === 'MEDIUM' ? '#D97706' : '#DC2626'
                }} aria-hidden="true" />
                {p}
              </dt>
              <dd>{statistics.byPriority[p]}</dd>
            </div>
          ))}
        </dl>
      </div>

      <div className="dashboard-columns">
        <div className="dashboard-col">
          <div className="dashboard-col-header">
            <h3>Assigned to me ({myTasks.length})</h3>
            <Link className="inline-link" to={'/orgs/' + org + '/projects'}>View projects →</Link>
          </div>
          {myTasks.length ? (
            <ul className="my-tasks-list">
              {myTasks.map(t => (
                <li key={t.id}>
                  <Link className="my-task-link" to={'/orgs/' + org + '/projects/' + t.projectId}>
                    <StatusDot status={t.status} />
                    <span className="truncate">{t.title}</span>
                  </Link>
                  <div className="my-task-meta">
                    <PriorityBadge priority={t.priority} />
                    {t.dueDate && <time className="text-xs text-[#737373] tabular-nums" dateTime={t.dueDate}>{t.dueDate}</time>}
                  </div>
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-[#737373] m-0">No tasks assigned to you.</p>
          )}
        </div>

        <section className="dashboard-col" aria-label="Recent activity">
          <div className="dashboard-col-header">
            <h3>Recent activity</h3>
          </div>
          <ActivityFeed entries={result.data.recentActivity} />
        </section>
      </div>
    </section>
  )
}
