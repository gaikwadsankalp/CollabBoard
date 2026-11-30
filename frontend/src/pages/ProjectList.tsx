import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { projectError, projects } from '../api/projects'
import { ProjectForm } from '../components/ProjectForm'
import { IconPlus } from '../components/Icons'
import type { Organization } from '../types/organization'

export function Pager({ page, pages, change }: { page: number; pages: number; change: (page: number) => void }) {
  if (pages <= 1 && page === 0) return null
  return (
    <div className="actions mt-3">
      <button className="secondary" disabled={page === 0} onClick={() => change(page - 1)}>Previous</button>
      <span className="text-xs text-[#737373] tabular-nums">Page {page + 1} of {Math.max(1, pages)}</span>
      <button className="secondary" disabled={page + 1 >= pages} onClick={() => change(page + 1)}>Next</button>
    </div>
  )
}

export function ProjectList({ org }: { org: Organization }) {
  const [page, setPage] = useState(0)
  const [sort, setSort] = useState('createdAt,desc')
  const [creating, setCreating] = useState(false)
  const query = useQuery({ queryKey: ['projects', org.id, page, sort], queryFn: () => projects.list(org.id, page, sort) })
  const navigate = useNavigate()
  const client = useQueryClient()
  return (
    <section className="project-section">
      <div className="section-heading mt-0">
        <h2>Projects</h2>
        <div className="project-toolbar mb-0">
          <label>
            Sort projects
            <select value={sort} onChange={e => { setPage(0); setSort(e.target.value) }}>
              <option value="createdAt,desc">Newest first</option>
              <option value="name,asc">Name A–Z</option>
              <option value="name,desc">Name Z–A</option>
              <option value="updatedAt,desc">Recently updated</option>
            </select>
          </label>
          {org.role !== 'MEMBER' && (
            <button onClick={() => setCreating(true)}>
              <IconPlus />Create project
            </button>
          )}
        </div>
      </div>
      {query.isPending ? <p className="loading" role="status">Loading projects…</p> : query.isError ? (
        <div role="alert" className="alert-banner flex items-center gap-3">
          <span>{projectError(query.error)}</span>
          <button className="secondary" onClick={() => void query.refetch()} disabled={query.isFetching}>Try again</button>
        </div>
      ) : (
        <>
          {query.data.content.length === 0 ? (
            <div className="empty">
              <p className="m-0 font-medium text-[#171717]">No projects on this page.</p>
              <small className="block mt-1 text-[#737373]">
                {page > 0 ? 'Use Previous to return to earlier projects.' : org.role === 'MEMBER' ? 'An owner or admin can create a project for your team.' : 'Choose Create project to start your first board.'}
              </small>
            </div>
          ) : (
            <ul className="project-grid">
              {query.data.content.map(project => (
                <li key={project.id}>
                  <Link to={'/orgs/' + org.id + '/projects/' + project.id}>{project.name}</Link>
                  {project.description && <p>{project.description}</p>}
                </li>
              ))}
            </ul>
          )}
          <Pager page={page} pages={query.data.totalPages} change={setPage} />
        </>
      )}
      {creating && <ProjectForm org={org.id} close={() => setCreating(false)} saved={project => {
        void client.invalidateQueries({ queryKey: ['projects', org.id] })
        void client.invalidateQueries({ queryKey: ['sidebar-projects', org.id] })
        navigate('/orgs/' + org.id + '/projects/' + project.id, { state: { message: 'Project created.' } })
      }} />}
    </section>
  )
}
