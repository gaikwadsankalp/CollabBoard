import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { QueryClient, QueryClientProvider, useQuery, useQueryClient } from '@tanstack/react-query'
import { NavLink, Navigate, useNavigate, useParams, useLocation } from 'react-router-dom'
import { organizationError, organizations } from '../api/organizations'
import { getSession, signOut } from '../api/auth'
import { Feedback, Modal, ValidatedForm } from '../components/Interface'
import { ConnectionStatus, LiveConnection } from '../components/LiveConnection'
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
  const [drawer, setDrawer] = useState(false)
  const [slot, setSlot] = useState<HTMLDivElement | null>(null)
  const [signingOut, setSigningOut] = useState(false)
  const [accountError, setAccountError] = useState('')
  const content = useRef<HTMLElement>(null)
  const previous = useRef<string | null>(null)
  useEffect(() => { setDrawer(false) }, [location.pathname])
  useEffect(() => {
    if (drawer || !content.current || previous.current === location.pathname) return
    content.current.focus()
    previous.current = location.pathname
  }, [location.pathname, drawer, mine.isPending, mine.isError])
  useEffect(() => {
    const media = window.matchMedia?.('(min-width: 761px)')
    const wider = () => { if (media?.matches) setDrawer(false) }
    media?.addEventListener('change', wider)
    return () => media?.removeEventListener('change', wider)
  }, [])
  const [error, setError] = useState('')
  const [creating, setCreating] = useState(false)
  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const name = String(new FormData(form).get('name'))
    if (!name.trim()) { setError('Enter an organization name.'); return }
    setCreating(true); setError('')
    try {
      const result = await organizations.create(name)
      await client.invalidateQueries({ queryKey: ['organizations'] })
      form.reset()
      navigate('/orgs/' + result.id)
    } catch (err) { setError(organizationError(err)) } finally { setCreating(false) }
  }
  if (mine.isPending) return <main role="status" className="loading p-10">Loading organizations…</main>
  if (mine.isError) return <main role="alert" className="p-10">{organizationError(mine.error)}</main>
  if (!orgId && mine.data.length) return <Navigate to={'/orgs/' + mine.data[0].id} replace />
  const createForm = <ValidatedForm onSubmit={create}><label>New organization<input name="name" required maxLength={100} /></label>
    <button disabled={creating}>Create organization</button><Feedback error={error} /></ValidatedForm>
  const navigation = <>
    {mine.data.length > 0 && <label>Organization<select value={orgId ?? ''} onChange={e => navigate('/orgs/' + e.target.value)}>
      {!mine.data.some(o => o.id === orgId) && <option value={orgId}>Select organization</option>}
      {mine.data.map(o => <option key={o.id} value={o.id}>{o.name}</option>)}</select></label>}
    {orgId && org.data && !org.isError && <nav aria-label="Workspace" onClick={e => { if ((e.target as Element).closest('a')) setDrawer(false) }}><NavLink end to={'/orgs/' + orgId}>Overview</NavLink>
      <NavLink to={'/orgs/' + orgId + '/projects'}>Projects</NavLink><NavLink to={'/orgs/' + orgId + '/settings'}>Settings</NavLink></nav>}
    {mine.data.length > 0 && createForm}
  </>
  return <div className="workspace">
    <a className="skip-link" href="#workspace-content">Skip to content</a>
    <aside className="sidebar"><p className="brand">CollabBoard</p>{navigation}</aside>
    <header className="topbar"><button className="menu-trigger secondary" aria-expanded={drawer} onClick={() => setDrawer(true)}>Menu</button>
      <ConnectionStatus /><div className="notification-slot" ref={setSlot}>
        {!projectId && <details><summary aria-label="Notifications (0)">🔔 <span>Notifications (0)</span></summary>
          <p>Open a project board to receive task updates.</p></details>}</div>
      <details className="account"><summary>Account</summary><div><b>{getSession()?.user.name}</b>
        <button disabled={signingOut} onClick={async () => {
          setSigningOut(true); setAccountError('')
          try { await signOut() } catch { setAccountError('Sign out failed. Please try again.') } finally { setSigningOut(false) }
        }}>Sign out</button><Feedback error={accountError} /></div></details></header>
    {drawer && <Modal drawer title="Workspace navigation" close={() => setDrawer(false)}>
      <button autoFocus className="secondary" onClick={() => setDrawer(false)}>Close menu</button>{navigation}</Modal>}
    <main id="workspace-content" tabIndex={-1} ref={content}>{orgId && org.isError ? <p role="alert">{organizationError(org.error)}</p> :
      orgId && org.isPending ? <p className="loading" role="status">Loading organization…</p> :
      org.data && projectId ? <ProjectBoard key={projectId} org={org.data} id={projectId} userId={userId} notificationSlot={slot} /> :
      org.data && settings ? <OrganizationSettings key={org.data.id} org={org.data} userId={userId} /> :
      <><h1>{org.data?.name ?? 'Your organizations'}</h1>
        {org.data ? <p>Your role: {org.data.role}</p> : <p>Create an organization to invite your team.</p>}
        {!mine.data.length && createForm}
        <Feedback message={location.state?.message} />
        {org.data && !projectsPage && <DashboardSummary org={org.data.id} user={userId} />}
        {org.data && <ProjectList key={org.data.id} org={org.data} />}
        {!projectsPage && children}</>}</main>
  </div>
}

export function Workspace(props: { userId: string; settings: boolean; children: ReactNode }) {
  const [client] = useState(() => new QueryClient({ defaultOptions: { queries: { retry: false } } }))
  return <QueryClientProvider client={client}><LiveConnection userId={props.userId}><WorkspaceView {...props} /></LiveConnection></QueryClientProvider>
}
