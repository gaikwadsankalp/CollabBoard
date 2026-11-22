import { createPortal } from 'react-dom'
import { Feedback } from '../components/Interface'
import { FormDialog } from '../components/ProjectForm'
import { useProjectEvents } from '../components/LiveConnection'
import { TaskDiscussion } from '../components/TaskDiscussion'
import { ProjectActivity } from '../components/ActivityFeed'
import { TaskBoard } from '../components/TaskBoard'
import { useEffect, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { organizations } from '../api/organizations'
import { projects, projectError } from '../api/projects'
import { ProjectForm } from '../components/ProjectForm'
import { TaskForm } from '../components/TaskForm'
import { Pager } from './ProjectList'
import { columnNames, statuses, priorities, type Filters, type Task, type Status, type Project } from '../types/project'
import type { Organization } from '../types/organization'

export function ProjectBoard({ org, id, userId, notificationSlot }: { org: Organization; id: string; userId: string; notificationSlot?: HTMLElement | null }) {
  const query = useQuery({ queryKey: ['project', org.id, id], queryFn: () => projects.get(id) })
  if (query.isPending) return <p className="loading" role="status">Loading project…</p>
  if (query.isError) return <p role="alert">{projectError(query.error)}</p>
  if (query.data.organizationId !== org.id) return <p role="alert">Resource not found.</p>
  return <Board org={org} project={query.data} userId={userId} notificationSlot={notificationSlot} />
}

const initialFilters: Filters = { q: '', status: '', assigneeId: '', priority: '', sort: 'createdAt,desc' }

function Board({ org, project, userId, notificationSlot }: { org: Organization; project: Project; userId: string; notificationSlot?: HTMLElement | null }) {
  const live = useProjectEvents(org.id, project.id, userId)
  const [notifications, setNotifications] = useState(false)
  const client = useQueryClient()
  const location = useLocation()
  const navigate = useNavigate()
  const [discussion, setDiscussion] = useState<Task | null>(null)
  const [activity, setActivity] = useState(false)
  const [editing, setEditing] = useState(false)
  const [form, setForm] = useState<{ status: Status; task?: Task } | null>(null)
  const [message, setMessage] = useState<string>(location.state?.message ?? '')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [list, setList] = useState(false)
  const [filters, setFilters] = useState(initialFilters)
  const [page, setPage] = useState(0)
  const [titleSearch, setTitleSearch] = useState('')
  useEffect(() => {
    const timer = window.setTimeout(() => {
      setFilters(current => current.q === titleSearch ? current : { ...current, q: titleSearch })
    }, 250)
    return () => window.clearTimeout(timer)
  }, [titleSearch])
  const id = project.id
  const board = useQuery({ queryKey: ['board', id], queryFn: () => projects.board(id) })
  const members = useQuery({ queryKey: ['members', org.id], queryFn: () => organizations.members(org.id) })
  const tasks = useQuery({ queryKey: ['tasks', id, filters, page], queryFn: () => projects.tasks(id, page, filters), enabled: list })
  const manager = org.role !== 'MEMBER'
  function changed(text: string) {
    void client.invalidateQueries({ queryKey: ['activity', id] })
    void client.invalidateQueries({ queryKey: ['dashboard', org.id] })
    setForm(null); setMessage(text); setError('')
    void client.invalidateQueries({ queryKey: ['board', id] })
    void client.invalidateQueries({ queryKey: ['tasks', id] })
  }
  async function remove(task?: Task) {
    if (!window.confirm(task ? 'Delete ' + task.title + '?' : 'Delete this project and its tasks, comments and history?')) return
    setBusy(true); setError('')
    try {
      if (task) { await projects.deleteTask(task.id); changed('Task deleted.') }
      else {
        await projects.delete(id)
        client.removeQueries({ queryKey: ['project', org.id, id], type: 'inactive' })
        void client.invalidateQueries({ queryKey: ['projects', org.id] })
        navigate('/orgs/' + org.id + '/projects', { replace: true, state: { message: 'Project deleted.' } })
      }
    } catch (err) { setError(projectError(err)) } finally { setBusy(false) }
  }
  function card(t: Task) {
    const assignee = members.data?.find(m => m.userId === t.assigneeId)
    const name = t.assigneeId ? assignee?.name ?? 'Assigned' : 'Unassigned'
    const overdue = t.dueDate && t.status !== 'DONE' && t.dueDate < new Date().toISOString().slice(0,10)
    return <><strong className={live.highlight === t.id ? 'live-highlight' : undefined}>{t.title}</strong>
      {t.description && <p>{t.description}</p>}
      <div className="task-meta"><span className={'priority priority-' + t.priority.toLowerCase()}>{t.priority}</span>
        <span><i className="avatar" aria-hidden="true">{t.assigneeId ? name.charAt(0).toUpperCase() : '–'}</i>{name}</span>
        {t.dueDate && <time dateTime={t.dueDate} className={overdue ? 'overdue' : ''}>{overdue ? 'Overdue' : 'Due'} · {t.dueDate}</time>}</div>
      {list && <p>{columnNames[t.status]}</p>}
      <div className="actions"><button className="secondary" onClick={() => setDiscussion(t)}>Discussion</button>{(manager || t.createdBy === userId || t.assigneeId === userId) &&
        <button className="secondary" disabled={!members.data || busy} onClick={() => setForm({ status: t.status, task: t })}>Edit task</button>}
        {(manager || t.createdBy === userId) && <button className="secondary" disabled={busy} onClick={() => remove(t)}>Delete task</button>}</div>
    </>
  }
  function filter(key: keyof Filters, value: string) { setPage(0); setFilters(old => ({ ...old, [key]: value })) }
  const bell = <div className="notifications"><button className="secondary" aria-label={'Notifications (' + live.unseen + ')'} aria-expanded={notifications} onClick={() => { setNotifications(!notifications); live.markRead() }}>
        <span aria-hidden="true">🔔</span> {live.unseen}</button>
    {notifications && <section aria-label="Live notifications">{live.notices.length ?
      <ol>{live.notices.map((text,index) => <li key={index}>{text}</li>)}</ol> : <p>No updates from teammates yet.</p>}</section>}
    </div>
  return <section className="project-detail">
    <Link to={'/orgs/' + org.id + '/projects'}>All projects</Link><h1>{project.name}</h1>
    {notificationSlot ? createPortal(bell, notificationSlot) : bell}
    <p className="board-status">{live.ready ? 'Board synced' : 'Connecting to board'}</p>
    <span className="latest-notice" aria-live="polite">{live.notices[0]}</span>
    {project.description && <p>{project.description}</p>}
    {manager && <div className="actions"><button className="secondary" onClick={() => setEditing(true)}>Edit project</button>
      <button className="secondary" disabled={busy} onClick={() => remove()}>Delete project</button></div>}
    <Feedback error={error} message={message} />
    {members.isError && <p role="alert">{projectError(members.error)}</p>}
    <div className="section-heading"><h2>Tasks{board.data && ' (' + statuses.reduce((n,s) => n + board.data[s].totalElements, 0) + ')'}</h2>
      <button onClick={() => setList(!list)}>{list ? 'View board' : 'Search and filter tasks'}</button></div>
    {list ? <>
      <div className="filters"><label>Search title<input value={titleSearch} onChange={e => { setPage(0); setTitleSearch(e.target.value) }} /></label>
        <label>Status<select value={filters.status} onChange={e => filter('status', e.target.value)}><option value="">All statuses</option>
          {statuses.map(s => <option key={s} value={s}>{columnNames[s]}</option>)}</select></label>
        <label>Priority<select value={filters.priority} onChange={e => filter('priority', e.target.value)}><option value="">All priorities</option>
          {priorities.map(p => <option key={p}>{p}</option>)}</select></label>
        <label>Assignee<select value={filters.assigneeId} onChange={e => filter('assigneeId', e.target.value)}><option value="">All assignees</option>
          {members.data?.map(m => <option key={m.id} value={m.userId}>{m.name}</option>)}</select></label>
        <label>Sort tasks<select value={filters.sort} onChange={e => filter('sort', e.target.value)}><option value="createdAt,desc">Newest first</option>
          <option value="title,asc">Title A–Z</option><option value="dueDate,asc">Due date</option></select></label></div>
      {tasks.isPending ? <p className="loading" role="status">Loading tasks…</p> : tasks.isError ? <p role="alert">{projectError(tasks.error)}</p> :
        <>{tasks.data.content.length ? <ul>{tasks.data.content.map(t => <li className="task-card" key={t.id}>{card(t)}</li>)}</ul> : <div className="empty"><p>No matching tasks.</p>
          <button className="secondary" onClick={() => { setTitleSearch(''); setFilters(initialFilters); setPage(0); setList(false) }}>Return to board</button></div>}
          <Pager page={page} pages={tasks.data.totalPages} change={setPage} /></>}
    </> : board.isPending ? <p className="loading" role="status">Loading board…</p> : board.isError ? <p role="alert">{projectError(board.error)}</p> :
      <TaskBoard board={board.data} card={card} canMove={t => !busy && (manager || t.createdBy === userId || t.assigneeId === userId)}
        add={members.data ? status => setForm({ status }) : undefined} showAll={s => { setList(true); filter('status', s) }}
        reload={async () => { await Promise.all([client.invalidateQueries({ queryKey: ['board', id] }),
          client.invalidateQueries({ queryKey: ['tasks', id] }), client.invalidateQueries({ queryKey: ['activity', id] })]) }}
        report={(text, failed) => { setError(failed ? text : ''); setMessage(failed ? '' : text) }} />}
    <button className="secondary" aria-expanded={activity} onClick={() => setActivity(!activity)}>{activity ? 'Hide project activity' : 'Show project activity'}</button>
    {activity && <ProjectActivity project={id} />}
    {discussion && <FormDialog title={discussion.title} close={() => setDiscussion(null)}>
      <TaskDiscussion task={discussion} user={userId} manager={manager} />
      <button type="button" onClick={() => setDiscussion(null)}>Close</button>
    </FormDialog>}
    {form && members.data && <TaskForm project={id} task={form.task} status={form.status} members={members.data}
      close={() => setForm(null)} saved={() => changed(form.task ? 'Task updated.' : 'Task created.')} >
      {form.task && <TaskDiscussion task={form.task} user={userId} manager={manager} />}
    </TaskForm>}
    {editing && <ProjectForm org={org.id} project={project} close={() => setEditing(false)} saved={updated => {
      client.setQueryData(['project', org.id, id], updated)
      void client.invalidateQueries({ queryKey: ['projects', org.id] })
      setEditing(false); setMessage('Project updated.')
    }} />}
  </section>
}
