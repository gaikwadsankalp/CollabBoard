import { useState, type FormEvent, type ReactNode } from 'react'
import { QueryClient, QueryClientProvider, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, Navigate, useNavigate, useParams, useLocation } from 'react-router-dom'
import { organizationError, organizations } from '../api/organizations'
import { LiveConnection } from '../components/LiveConnection'
import { DashboardSummary } from '../components/DashboardSummary'
import { ProjectList } from './ProjectList'
import { ProjectBoard } from './ProjectBoard'
import { OrganizationSettings } from './OrganizationSettings'

function WorkspaceView({ userId, settings, children }: { userId: string; settings: boolean; children: ReactNode }) {
  const { orgId, projectId } = useParams()
  const location = useLocation()
  const projectsPage = location.pathname.endsWith('/projects')
  const navigate = useNavigate()
  const client = useQueryClient()
  const mine = useQuery({ queryKey: ['organizations'], queryFn: organizations.mine })
  const org = useQuery({ queryKey: ['organization', orgId], queryFn: () => organizations.get(orgId!), enabled: !!orgId })
  const [error, setError] = useState('')
  const [creating, setCreating] = useState(false)
  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const name = String(new FormData(form).get('name'))
    setCreating(true); setError('')
    try {
      const result = await organizations.create(name)
      await client.invalidateQueries({ queryKey: ['organizations'] })
      form.reset()
      navigate('/orgs/' + result.id)
    } catch (err) { setError(organizationError(err)) } finally { setCreating(false) }
  }
  if (mine.isPending) return <main role="status" className="p-10">Loading organizations…</main>
  if (mine.isError) return <main role="alert" className="p-10">{organizationError(mine.error)}</main>
  if (!orgId && mine.data.length) return <Navigate to={'/orgs/' + mine.data[0].id} replace />
  return <main className="workspace">
    <aside><h2>CollabBoard</h2>
      {mine.data.length > 0 && <label>Organization<select value={orgId ?? ''} onChange={e => navigate('/orgs/' + e.target.value)}>
        {!mine.data.some(o => o.id === orgId) && <option value={orgId}>Select organization</option>}
        {mine.data.map(o => <option key={o.id} value={o.id}>{o.name}</option>)}</select></label>}
      {orgId && org.data && !org.isError && <nav><Link to={'/orgs/' + orgId}>Overview</Link><Link to={'/orgs/' + orgId + '/projects'}>Projects</Link><Link to={'/orgs/' + orgId + '/settings'}>Settings</Link></nav>}
      <form onSubmit={create}><label>New organization<input name="name" required maxLength={100} /></label>
        <button disabled={creating}>Create organization</button></form>
      {error && <p role="alert">{error}</p>}
    </aside>
    <article>{orgId && org.isError ? <p role="alert">{organizationError(org.error)}</p> :
      orgId && org.isPending ? <p role="status">Loading organization…</p> :
      org.data && projectId ? <ProjectBoard key={projectId} org={org.data} id={projectId} userId={userId} /> :
      org.data && settings ? <OrganizationSettings key={org.data.id} org={org.data} userId={userId} /> :
      <><h1>{org.data?.name ?? 'Your organizations'}</h1>
        {org.data ? <p>Your role: {org.data.role}</p> : <p>Create an organization to invite your team.</p>}
        {location.state?.message && <p role="status">{location.state.message}</p>}
        {org.data && !projectsPage && <DashboardSummary org={org.data.id} user={userId} />}
        {org.data && <ProjectList key={org.data.id} org={org.data} />}
        {!projectsPage && children}</>}</article>
  </main>
}

export function Workspace(props: { userId: string; settings: boolean; children: ReactNode }) {
  const [client] = useState(() => new QueryClient({ defaultOptions: { queries: { retry: false } } }))
  return <QueryClientProvider client={client}><LiveConnection userId={props.userId}><WorkspaceView {...props} /></LiveConnection></QueryClientProvider>
}
