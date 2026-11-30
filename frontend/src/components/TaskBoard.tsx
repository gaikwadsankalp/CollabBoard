import { useRef, useState, type ReactNode } from 'react'
import { DndContext, KeyboardSensor, PointerSensor, closestCenter, pointerWithin, useDroppable,
  useSensor, useSensors, type CollisionDetection, type DragEndEvent, type KeyboardCoordinateGetter, type UniqueIdentifier } from '@dnd-kit/core'
import { SortableContext, sortableKeyboardCoordinates, useSortable } from '@dnd-kit/sortable'
import { columnNames, statuses, type Board, type Status, type Task } from '../types/project'
import { conflictingTask, projectError, projects } from '../api/projects'
import { IconGrip, IconPlus, StatusDot } from './Icons'

function Column({ status, children }: { status: Status; children: ReactNode }) {
  const { setNodeRef, isOver } = useDroppable({ id: status })
  return <section ref={setNodeRef} className={`col-${status.toLowerCase()}${isOver ? ' drop-target' : ''}`}>{children}</section>
}

function Card({ task, allowed, children }: { task: Task; allowed: boolean; children: ReactNode }) {
  const { setNodeRef, setActivatorNodeRef, attributes, listeners, isDragging, isOver, transform } =
    useSortable({ id: task.id, disabled: { draggable: !allowed, droppable: false } })
  return (
    <li ref={setNodeRef} style={isDragging && transform ? {
      transform: 'translate3d(' + transform.x + 'px,' + transform.y + 'px,0)', position: 'relative', zIndex: 1,
    } : undefined} className={'task-card' + (isDragging ? ' dragging' : isOver ? ' drop-target' : '')}>
      {children}
      {allowed && (
        <div className="mt-2 flex justify-end">
          <button type="button" className="secondary ghost drag-handle" ref={setActivatorNodeRef}
            {...attributes} {...listeners} aria-label={'Move ' + task.title}>
            <IconGrip />Move
          </button>
        </div>
      )}
    </li>
  )
}

const detectTarget: CollisionDetection = args => {
  if (!args.pointerCoordinates) return closestCenter(args)
  const hits = pointerWithin(args)
  const card = hits.find(hit => !statuses.includes(hit.id as Status))
  return card ? [card] : hits
}

export function TaskBoard({ board, canMove, card, add, showAll, reload, report }: {
  board: Board; canMove: (t: Task) => boolean; card: (t: Task) => ReactNode
  add?: (status: Status) => void; showAll: (status: Status) => void
  reload: () => Promise<void>; report: (message: string, failed: boolean) => void
}) {
  const [preview, setPreview] = useState<Board>()
  const picked = useRef<Task | undefined>(undefined)
  const keyboardTarget = useRef<UniqueIdentifier | null>(null)
  const data = preview ?? board
  const cards = statuses.flatMap(status => data[status].content)

  // Horizontal keyboard moves follow the board's status order, rather than
  // relying on the changing dimensions of cards and columns after a redesign.
  const keyboardCoordinates: KeyboardCoordinateGetter = (event, args) => {
    if (event.code !== 'ArrowLeft' && event.code !== 'ArrowRight') {
      const coordinates = sortableKeyboardCoordinates(event, args)
      if (coordinates) keyboardTarget.current = null
      return coordinates
    }
    event.preventDefault()
    const { active, over, collisionRect, droppableRects, droppableContainers } = args.context
    if (!active || !collisionRect) return
    const current = keyboardTarget.current ?? over?.id ?? active.id
    const status = statuses.find(s => s === current) ?? cards.find(t => t.id === current)?.status ?? picked.current?.status
    if (!status) return
    const next = statuses[statuses.indexOf(status) + (event.code === 'ArrowRight' ? 1 : -1)]
    if (!next) return
    const target = droppableContainers.get(next)
    const rect = droppableRects.get(next)
    if (!target || target.disabled || !rect) return
    keyboardTarget.current = next
    return {
      x: rect.left + (rect.width - collisionRect.width) / 2,
      y: rect.top + (rect.height - collisionRect.height) / 2,
    }
  }

  const detectBoardTarget: CollisionDetection = args => {
    const target = keyboardTarget.current
    if (!args.pointerCoordinates && target !== null && args.droppableContainers.some(container => container.id === target)) {
      return [{ id: target }]
    }
    return detectTarget(args)
  }

  const sensors = useSensors(useSensor(PointerSensor, { activationConstraint: { distance: 4 } }),
    useSensor(KeyboardSensor, { coordinateGetter: keyboardCoordinates }))

  async function drop({ over, active }: DragEndEvent) {
    const task = picked.current
    picked.current = undefined
    keyboardTarget.current = null
    if (!task || preview || !over || over.id === active.id) return
    const target = cards.find(t => t.id === over.id)
    const status = target?.status ?? statuses.find(s => s === over.id)
    if (!status) return
    const column = board[status]
    const remaining = column.content.filter(t => t.id !== task.id)
    let index = target ? remaining.findIndex(t => t.id === target.id) : remaining.length
    if (target && task.status === status && column.content.indexOf(target) > column.content.findIndex(t => t.id === task.id)) index++
    // In a capped column the next hidden position is unknown. Insert before the last visible card.
    if (column.totalPages > 1 && index === remaining.length) index = Math.max(0, index - 1)
    const before = remaining[index - 1]?.position, after = remaining[index]?.position
    const position = before === undefined ? (after ?? 1) - 1 : after === undefined ? before + 1 : before / 2 + after / 2
    if (!Number.isFinite(position) || (before !== undefined && position <= before) || (after !== undefined && position >= after)) {
      report('There is no space between these positions. Choose another spot.', true)
      return
    }
    const next = { ...board }
    const moved = { ...task, status, position }
    for (const s of new Set([task.status, status])) {
      const page = board[s]
      const content = page.content.filter(t => t.id !== task.id)
      if (s === status) content.splice(index, 0, moved)
      const totalElements = page.totalElements + Number(s === status) - Number(s === task.status)
      next[s] = { ...page, content: content.slice(0, page.size), totalElements, totalPages: Math.ceil(totalElements / page.size) }
    }
    setPreview(next)
    try {
      await projects.moveTask(task.id, status, position, task.version)
      report('Task moved.', false)
    } catch (error) {
      setPreview(undefined)
      if (conflictingTask(error)) {
        report('This task changed. Loading the latest board.', true)
        try { await projects.task(task.id) } catch (readError) { report(projectError(readError), true) }
      } else report(projectError(error), true)
    } finally {
      try { await reload() } finally { setPreview(undefined) }
    }
  }
  return (
    <DndContext sensors={sensors} collisionDetection={detectBoardTarget}
      onDragStart={({ active }) => {
        keyboardTarget.current = null
        picked.current = cards.find(t => t.id === active.id)
      }}
      onDragCancel={() => { picked.current = undefined; keyboardTarget.current = null }} onDragEnd={drop}>
      <div className="kanban">
        {statuses.map(s => (
          <Column key={s} status={s}>
            <div className="kanban-col-header">
              <h3><StatusDot status={s} />{columnNames[s]} ({data[s].totalElements})</h3>
            </div>
            <SortableContext items={data[s].content.map(t => t.id)}>
              {data[s].content.length ? (
                <ul>
                  {data[s].content.map(t => (
                    <Card key={t.id} task={t} allowed={!preview && canMove(t)}>{card(t)}</Card>
                  ))}
                </ul>
              ) : (
                <p>No tasks.</p>
              )}
            </SortableContext>
            <button className="kanban-add-btn" disabled={!add} onClick={() => add?.(s)}>
              <IconPlus />Add task
            </button>
            {data[s].totalPages > 1 && (
              <button className="secondary w-full mt-2" onClick={() => showAll(s)}>View all in column</button>
            )}
          </Column>
        ))}
      </div>
    </DndContext>
  )
}
