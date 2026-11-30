import type { Priority, Status } from '../types/project'

export function BrandMark() {
  return (
    <span className="brand-mark" aria-hidden="true">
      <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
        <rect x="2" y="2.5" width="3.5" height="11" rx="0.75" fill="currentColor" />
        <rect x="6.75" y="2.5" width="3.5" height="7.5" rx="0.75" fill="currentColor" />
        <rect x="11.5" y="2.5" width="2.5" height="9.5" rx="0.75" fill="currentColor" opacity="0.65" />
      </svg>
    </span>
  )
}

export function initials(name?: string | null): string {
  const parts = (name ?? '').trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) return '–'
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase()
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase()
}

export function Avatar({ name, size = 'sm' }: { name?: string | null; size?: 'xs' | 'sm' | 'md' }) {
  return (
    <i className={`avatar avatar-${size}`} aria-hidden="true">
      {initials(name)}
    </i>
  )
}

export function PriorityBadge({ priority }: { priority: Priority }) {
  return (
    <span className={`priority priority-${priority.toLowerCase()}`}>
      <span className="priority-dot" aria-hidden="true" />
      {priority}
    </span>
  )
}

export function StatusDot({ status }: { status: Status }) {
  return <span className={`status-dot status-dot-${status.toLowerCase()}`} aria-hidden="true" />
}

export function IconOverview() {
  return (
    <svg className="ui-icon" width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M2.5 7.2L8 2.5L13.5 7.2V13.25C13.5 13.66 13.16 14 12.75 14H3.25C2.84 14 2.5 13.66 2.5 13.25V7.2Z" stroke="currentColor" strokeWidth="1.35" strokeLinejoin="round" />
      <path d="M6.25 14V9.25H9.75V14" stroke="currentColor" strokeWidth="1.35" strokeLinejoin="round" />
    </svg>
  )
}

export function IconProjects() {
  return (
    <svg className="ui-icon" width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M2 4.25C2 3.56 2.56 3 3.25 3H6.1L7.5 4.5H12.75C13.44 4.5 14 5.06 14 5.75V12.25C14 12.94 13.44 13.5 12.75 13.5H3.25C2.56 13.5 2 12.94 2 12.25V4.25Z" stroke="currentColor" strokeWidth="1.35" strokeLinejoin="round" />
    </svg>
  )
}

export function IconSettings() {
  return (
    <svg className="ui-icon" width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <circle cx="8" cy="8" r="2.25" stroke="currentColor" strokeWidth="1.35" />
      <path d="M8 1.75V3.1M8 12.9V14.25M14.25 8H12.9M3.1 8H1.75M12.42 3.58L11.46 4.54M4.54 11.46L3.58 12.42M12.42 12.42L11.46 11.46M4.54 4.54L3.58 3.58" stroke="currentColor" strokeWidth="1.35" strokeLinecap="round" />
    </svg>
  )
}

export function IconOrg() {
  return (
    <svg className="ui-icon" width="15" height="15" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <rect x="2.5" y="2.5" width="11" height="11" rx="2" stroke="currentColor" strokeWidth="1.35" />
      <circle cx="8" cy="6.25" r="1.5" stroke="currentColor" strokeWidth="1.25" />
      <path d="M5.25 11.5C5.75 9.95 6.8 9.25 8 9.25C9.2 9.25 10.25 9.95 10.75 11.5" stroke="currentColor" strokeWidth="1.25" strokeLinecap="round" />
    </svg>
  )
}

export function IconPlus() {
  return (
    <svg className="ui-icon" width="14" height="14" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M8 3V13M3 8H13" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
    </svg>
  )
}

export function IconSearch() {
  return (
    <svg className="ui-icon" width="14" height="14" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <circle cx="7" cy="7" r="4.5" stroke="currentColor" strokeWidth="1.4" />
      <path d="M10.5 10.5L13.5 13.5" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" />
    </svg>
  )
}

export function IconBell() {
  return (
    <svg className="ui-icon" width="15" height="15" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M4.25 6.5C4.25 4.43 5.93 2.75 8 2.75C10.07 2.75 11.75 4.43 11.75 6.5V9.5L13 11.25H3L4.25 9.5V6.5Z" stroke="currentColor" strokeWidth="1.35" strokeLinejoin="round" />
      <path d="M6.75 12.75C7 13.35 7.45 13.75 8 13.75C8.55 13.75 9 13.35 9.25 12.75" stroke="currentColor" strokeWidth="1.35" strokeLinecap="round" />
    </svg>
  )
}

export function IconMenu() {
  return (
    <svg className="ui-icon" width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M2.5 4.5H13.5M2.5 8H13.5M2.5 11.5H13.5" stroke="currentColor" strokeWidth="1.45" strokeLinecap="round" />
    </svg>
  )
}

export function IconGrip() {
  return (
    <svg className="ui-icon" width="13" height="13" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <circle cx="5.5" cy="4" r="1" fill="currentColor" />
      <circle cx="10.5" cy="4" r="1" fill="currentColor" />
      <circle cx="5.5" cy="8" r="1" fill="currentColor" />
      <circle cx="10.5" cy="8" r="1" fill="currentColor" />
      <circle cx="5.5" cy="12" r="1" fill="currentColor" />
      <circle cx="10.5" cy="12" r="1" fill="currentColor" />
    </svg>
  )
}

export function IconCalendar() {
  return (
    <svg className="ui-icon" width="13" height="13" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <rect x="2.25" y="3.25" width="11.5" height="10.5" rx="1.5" stroke="currentColor" strokeWidth="1.3" />
      <path d="M2.25 6.5H13.75M5.5 1.75V4M10.5 1.75V4" stroke="currentColor" strokeWidth="1.3" strokeLinecap="round" />
    </svg>
  )
}

export function IconComment() {
  return (
    <svg className="ui-icon" width="13" height="13" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M3 3.5H13C13.55 3.5 14 3.95 14 4.5V10.5C14 11.05 13.55 11.5 13 11.5H6.5L3.5 13.75V11.5H3C2.45 11.5 2 11.05 2 10.5V4.5C2 3.95 2.45 3.5 3 3.5Z" stroke="currentColor" strokeWidth="1.3" strokeLinejoin="round" />
    </svg>
  )
}

export function IconCheck() {
  return (
    <svg className="ui-icon" width="14" height="14" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <circle cx="8" cy="8" r="6" fill="currentColor" />
      <path d="M5.5 8.2L7.2 9.9L10.7 6.4" stroke="#FFFFFF" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function IconArrowLeft() {
  return (
    <svg className="ui-icon" width="14" height="14" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M10 3.5L5.5 8L10 12.5" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function IconChevronDown() {
  return (
    <svg className="ui-icon" width="12" height="12" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M4 6L8 10L12 6" stroke="currentColor" strokeWidth="1.45" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}
