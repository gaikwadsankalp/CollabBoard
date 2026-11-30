import { createPortal } from 'react-dom'
import { Feedback } from '../components/Interface'
import { FormDialog } from '../components/ProjectForm'
import { useProjectEvents } from '../components/LiveConnection'
import { TaskDiscussion } from '../components/TaskDiscussion'
import { ProjectActivity } from '../components/ActivityFeed'
import { TaskBoard } from '../components/TaskBoard'
import { Avatar, IconBell, IconCalendar, IconComment, IconPlus, PriorityBadge } from '../components/Icons'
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
        void client.invalidateQueries({ queryKey: ['sidebar-projects', org.id] })
        navigate('/orgs/' + org.id + '/projects', { replace: true, state: { message: 'Project deleted.' } })
      }
    } catch (err) { setError(projectError(err)) } finally { setBusy(false) }
  }
  function card(t: Task) {
    const assignee = members.data?.find(m => m.userId === t.assigneeId)
    const name = t.assigneeId ? assignee?.name ?? 'Assigned' : 'Unassigned'
    const overdue = t.dueDate && t.status !== 'DONE' && t.dueDate < new Date().toISOString().slice(0, 10)
    return (
      <>
        <div className="task-card-top">
          <strong className={live.highlight === t.id ? 'live-highlight' : undefined}>{t.title}</strong>
        </div>
        {t.description && <p className="task-card-desc">{t.description}</p>}
        <div className="task-meta">
          <PriorityBadge priority={t.priority} />
          <span className="task-assignee">
            <Avatar name={t.assigneeId ? name : null} size="xs" />
            {name}
          </span>
          {t.dueDate && (
            <time dateTime={t.dueDate} className={'task-due' + (overdue ? ' overdue' : '')}>
              <IconCalendar />{overdue ? 'Overdue' : 'Due'} · {t.dueDate}
            </time>
          )}
        </div>
        {list && <p className="text-xs font-medium text-[#737373] mt-2 mb-0">{columnNames[t.status]}</p>}
        <div className="task-card-actions">
          <button className="ghost task-action" aria-label="Discussion" title="Discussion" onClick={() => setDiscussion(t)}>
            <span aria-hidden="true"><IconComment /></span><span className="sr-only">Discussion</span>
          </button>
          {(manager || t.createdBy === userId || t.assigneeId === userId) && (
            <button className="ghost task-action" aria-label="Edit task" title="Edit task" disabled={!members.data || busy} onClick={() => setForm({ status: t.status, task: t })}>
              <svg aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round"><path d="m14 5 5 5M4 20l5-1 12-12a2.1 2.1 0 0 0-4-4L5 15l-1 5Z" /></svg>
              <span className="sr-only">Edit task</span>
            </button>
          )}
          {(manager || t.createdBy === userId) && (
            <button className="ghost task-action task-action-delete" aria-label="Delete task" title="Delete task" disabled={busy} onClick={() => remove(t)}>
              <svg aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round"><path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5m4-5v5" /></svg>
              <span className="sr-only">Delete task</span>
            </button>
          )}
        </div>
      </>
    )
  }
  function filter(key: keyof Filters, value: string) { setPage(0); setFilters(old => ({ ...old, [key]: value })) }
  const bell = (
    <div className="notifications">
      <button className="secondary" aria-label={'Notifications (' + live.unseen + ')'} aria-expanded={notifications} onClick={() => { setNotifications(!notifications); live.markRead() }}>
        <IconBell /> {live.unseen}
      </button>
      {notifications && (
        <section aria-label="Live notifications">
          {live.notices.length ? <ol>{live.notices.map((text, index) => <li key={index}>{text}</li>)}</ol> : <p className="m-0 text-[#737373]">No updates from teammates yet.</p>}
        </section>
      )}
    </div>
  )
  const totalTasks = board.data ? statuses.reduce((n, s) => n + board.data[s].totalElements, 0) : null
  const memberPreview = members.data?.slice(0, 3) ?? []
  const extraMembers = Math.max(0, (members.data?.length ?? 0) - 3)

  return (
    <section className="project-detail">
      <div className="breadcrumb">
        <Link to={'/orgs/' + org.id + '/projects'}>All projects</Link>
        <span aria-hidden="true">/</span>
        <span>{project.name}</span>
      </div>

      <div className="page-header mb-3">
        <div>
          <h1>{project.name}</h1>
          {project.description && <p className="page-subtitle">{project.description}</p>}
          <div className="flex items-center gap-3 flex-wrap mt-2">
            <p className="board-status m-0">{live.ready ? 'Board synced' : 'Connecting to board'}</p>
            <span className="latest-notice" aria-live="polite">{live.notices[0]}</span>
          </div>
        </div>
        <div className="board-header-right">
          {memberPreview.length > 0 && (
            <div className="avatar-stack" aria-hidden="true">
              {memberPreview.map(m => <Avatar key={m.id} name={m.name} size="sm" />)}
              {extraMembers > 0 && <span className="avatar-overflow">+{extraMembers}</span>}
            </div>
          )}
          {manager && (
            <>
              <button className="secondary" onClick={() => setEditing(true)}>Edit project</button>
              <button className="secondary" disabled={busy} onClick={() => remove()}>Delete project</button>
            </>
          )}
          {members.data && (
            <button onClick={() => setForm({ status: 'TODO' })}>
              <IconPlus />New task
            </button>
          )}
        </div>
      </div>

      {notificationSlot ? createPortal(bell, notificationSlot) : bell}
      <Feedback error={error} message={message} />
      {members.isError && <p role="alert">{projectError(members.error)}</p>}

      <div className="underline-tabs">
        <div className="underline-tab-list">
          <button type="button" className={'tab-btn' + (!list ? ' active' : '')} onClick={() => setList(false)}>
            {list ? 'View board' : 'Board'}
          </button>
          <button type="button" className={'tab-btn' + (list ? ' active' : '')} onClick={() => setList(true)}>
            Search and filter tasks
          </button>
          <button type="button" className={'tab-btn' + (activity ? ' active' : '')} aria-expanded={activity} onClick={() => setActivity(!activity)}>
            {activity ? 'Hide project activity' : 'Show project activity'}
          </button>
        </div>
        <h2 className="m-0 text-xs font-medium text-[#737373] pb-2">
          Tasks{totalTasks !== null && ' (' + totalTasks + ')'}
        </h2>
      </div>

      {list ? (
        <>
          <div className="filters">
            <label>Search title<input placeholder="Search tasks…" value={titleSearch} onChange={e => { setPage(0); setTitleSearch(e.target.value) }} /></label>
            <label>Status<select value={filters.status} onChange={e => filter('status', e.target.value)}><option value="">All statuses</option>
              {statuses.map(s => <option key={s} value={s}>{columnNames[s]}</option>)}</select></label>
            <label>Priority<select value={filters.priority} onChange={e => filter('priority', e.target.value)}><option value="">All priorities</option>
              {priorities.map(p => <option key={p}>{p}</option>)}</select></label>
            <label>Assignee<select value={filters.assigneeId} onChange={e => filter('assigneeId', e.target.value)}><option value="">All assignees</option>
              {members.data?.map(m => <option key={m.id} value={m.userId}>{m.name}</option>)}</select></label>
            <label>Sort tasks<select value={filters.sort} onChange={e => filter('sort', e.target.value)}><option value="createdAt,desc">Newest first</option>
              <option value="title,asc">Title A–Z</option><option value="dueDate,asc">Due date</option></select></label>
          </div>
          {tasks.isPending ? <p className="loading" role="status">Loading tasks…</p> : tasks.isError ? <p role="alert">{projectError(tasks.error)}</p> : (
            <>
              {tasks.data.content.length ? (
                <ul className="task-list-view">{tasks.data.content.map(t => <li className="task-card" key={t.id}>{card(t)}</li>)}</ul>
              ) : (
                <div className="empty">
                  <p className="m-0 font-medium text-[#171717]">No matching tasks.</p>
                  <button className="secondary mt-3" onClick={() => { setTitleSearch(''); setFilters(initialFilters); setPage(0); setList(false) }}>Return to board</button>
                </div>
              )}
              <Pager page={page} pages={tasks.data.totalPages} change={setPage} />
            </>
          )}
        </>
      ) : board.isPending ? (
        <p className="loading" role="status">Loading board…</p>
      ) : board.isError ? (
        <p role="alert">{projectError(board.error)}</p>
      ) : (
        <TaskBoard board={board.data} card={card} canMove={t => !busy && (manager || t.createdBy === userId || t.assigneeId === userId)}
          add={members.data ? s => setForm({ status: s }) : undefined} showAll={s => { setList(true); filter('status', s) }}
          reload={async () => {
            await Promise.all([
              client.invalidateQueries({ queryKey: ['board', id] }),
              client.invalidateQueries({ queryKey: ['tasks', id] }),
              client.invalidateQueries({ queryKey: ['activity', id] }),
            ])
          }}
          report={(text, failed) => { setError(failed ? text : ''); setMessage(failed ? '' : text) }} />
      )}

      {activity && <ProjectActivity project={id} />}

      {discussion && (
        <FormDialog title={discussion.title} className="task-dialog" close={() => setDiscussion(null)}>
          <TaskDiscussion task={discussion} user={userId} manager={manager} />
          <div className="actions justify-end mt-4 pt-3 border-t border-[#EFEFEF]">
            <button type="button" className="secondary" onClick={() => setDiscussion(null)}>Close</button>
          </div>
        </FormDialog>
      )}

      {form && members.data && (
        <TaskForm project={id} task={form.task} status={form.status} members={members.data}
          close={() => setForm(null)} saved={() => changed(form.task ? 'Task updated.' : 'Task created.')}>
          {form.task && <TaskDiscussion task={form.task} user={userId} manager={manager} />}
        </TaskForm>
      )}

      {editing && (
        <ProjectForm org={org.id} project={project} close={() => setEditing(false)} saved={updated => {
          client.setQueryData(['project', org.id, id], updated)
          void client.invalidateQueries({ queryKey: ['projects', org.id] })
          void client.invalidateQueries({ queryKey: ['sidebar-projects', org.id] })
          setEditing(false); setMessage('Project updated.')
        }} />
      )}
    </section>
  )
}
