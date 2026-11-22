import { ActivityFeed } from './ActivityFeed'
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
  return <section aria-label="Task overview"><h2>Task overview</h2>
    <dl className="dashboard-counts">{statuses.map(status => <div key={status}><dt>{columnNames[status]}</dt><dd>{statistics.byStatus[status]}</dd></div>)}
      <div><dt>Overdue</dt><dd>{statistics.overdue}</dd></div><div><dt>Assigned to me</dt><dd>{myTasks.length}</dd></div></dl>
    <h3>By priority</h3><dl className="dashboard-counts">{priorities.map(p =>
      <div key={p}><dt>{p}</dt><dd>{statistics.byPriority[p]}</dd></div>)}</dl>
    <h3>Assigned to me ({myTasks.length})</h3>
    {myTasks.length ? <ul>{myTasks.map(t => <li key={t.id}><Link to={'/orgs/' + org + '/projects/' + t.projectId}>{t.title}</Link></li>)}</ul>
      : <p>No tasks assigned to you.</p>}
    <section aria-label="Recent activity"><h3>Recent activity</h3><ActivityFeed entries={result.data.recentActivity} /></section>
  </section>
}
