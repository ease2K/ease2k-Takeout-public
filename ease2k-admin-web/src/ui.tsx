import { cloneElement, useCallback, useEffect, useId, useRef, useState } from 'react'
import type { FormEvent, ReactElement, ReactNode } from 'react'
import { AlertCircle, ChevronLeft, ChevronRight, Ellipsis, Inbox, X } from 'lucide-react'
import { api, ApiUnavailableError, errorMessage } from './api'
import type { Page } from './api'

export const categoryTypes = { 1: '菜品分类', 2: '套餐分类' }
export const orderStatuses = {
  1: '待付款',
  2: '待接单',
  3: '待派送',
  4: '派送中',
  5: '已完成',
  6: '已取消',
}

export function dateText(value?: string) {
  return value?.replace('T', ' ').slice(0, 19) || '—'
}

const currency = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' })

export function money(value?: number) {
  return value == null ? '—' : currency.format(value)
}

export function Status({ active, pending, children }: { active?: boolean; pending?: boolean; children: ReactNode }) {
  return <span className={`status ${active ? 'active' : pending ? 'pending' : ''}`}>{children}</span>
}

export function ErrorNotice({ message, retry }: { message: string; retry?: () => void }) {
  if (!message) return null
  return (
    <div className="error-notice" role="alert">
      <AlertCircle size={17} /><span>{message}</span>
      {retry && <button type="button" className="text-button" onClick={retry}>重试</button>}
    </div>
  )
}

export function Empty({ text = '暂无数据' }: { text?: string }) {
  return <div className="empty"><Inbox size={28} aria-hidden="true" /><span>{text}</span></div>
}

export function Table({ headers, children }: { headers: ReactNode[]; children: ReactNode }) {
  return (
    <div className="table-scroll">
      <table>
        <thead><tr>{headers.map((header, index) => <th key={index} scope="col">{header}</th>)}</tr></thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  )
}

export function MoreActions({ name, actions }: {
  name: string
  actions: { label: string; danger?: boolean; run: () => void }[]
}) {
  const id = useId()
  const popover = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)

  useEffect(() => {
    if (!open) return
    function close() {
      if (popover.current?.matches(':popover-open')) popover.current.hidePopover()
    }
    window.addEventListener('scroll', close, true)
    window.addEventListener('resize', close)
    return () => {
      window.removeEventListener('scroll', close, true)
      window.removeEventListener('resize', close)
    }
  }, [open])

  function position(trigger: HTMLButtonElement) {
    const panel = popover.current
    if (!panel) return
    const rect = trigger.getBoundingClientRect()
    const spaceBelow = document.documentElement.clientHeight - rect.bottom
    panel.style.setProperty('--actions-right', `${Math.max(8, document.documentElement.clientWidth - rect.right)}px`)
    panel.style.setProperty('--actions-top', `${spaceBelow < actions.length * 40 + 20 ? rect.top - 5 : rect.bottom + 5}px`)
    panel.classList.toggle('opens-up', spaceBelow < actions.length * 40 + 20)
  }

  return (
    <>
      <button type="button" className="icon-button more-actions-trigger" aria-label={`${name}的更多操作`}
        popoverTarget={id} onClick={(event) => position(event.currentTarget)}><Ellipsis size={19} /></button>
      <div id={id} ref={popover} className="more-actions" popover="auto" role="group"
        aria-label={`${name}的更多操作`} onToggle={(event) => {
          const panel = event.currentTarget
          const isOpen = panel.matches(':popover-open')
          setOpen(isOpen)
          if (isOpen) panel.querySelector('button')?.focus({ preventScroll: true })
        }}>
        {actions.map(({ label, danger, run }) => (
          <button key={label} type="button" className={`text-button${danger ? ' danger' : ''}`}
            onClick={() => { popover.current?.hidePopover(); run() }}>{label}</button>
        ))}
      </div>
    </>
  )
}

export function Field({ label, children, controlId }: {
  label: string; children: ReactElement<{ id?: string }>; controlId?: string
}) {
  const fieldId = useId()
  return (
    <div className="field">
      <label htmlFor={controlId ?? fieldId}>{label}</label>
      {controlId ? children : cloneElement(children, { id: fieldId })}
    </div>
  )
}

export function Modal({ title, onClose, busy = false, children }: {
  title: string; onClose: () => void; busy?: boolean; children: ReactNode
}) {
  const dialog = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    const current = dialog.current
    current?.showModal()
    return () => current?.close()
  }, [])

  return (
    <dialog ref={dialog} aria-label={title} onCancel={(event) => { event.preventDefault(); if (!busy) onClose() }}>
      <div className="dialog-heading">
        <h2>{title}</h2>
        <button className="icon-button" type="button" aria-label="关闭" disabled={busy} onClick={onClose}><X size={20} /></button>
      </div>
      {children}
    </dialog>
  )
}

export function Confirm({ title, detail, onClose, action, onDone }: {
  title: string; detail: string; onClose: () => void; action: () => Promise<unknown>; onDone: () => void
}) {
  const operation = useOperation()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    void operation.run(action, onDone)
  }
  return (
    <Modal title={title} onClose={onClose} busy={operation.busy}>
      <form onSubmit={submit} className="form">
        <p>{detail}</p>
        <ErrorNotice message={operation.error} />
        <FormActions onClose={onClose} busy={operation.busy} label="确认" />
      </form>
    </Modal>
  )
}

export function FormActions({ onClose, busy, label = '保存', disabled = false }: {
  onClose: () => void; busy: boolean; label?: string; disabled?: boolean
}) {
  return (
    <div className="form-actions">
      <button type="button" className="button" onClick={onClose} disabled={busy}>取消</button>
      <button className="button primary" disabled={busy || disabled}>{busy ? '处理中…' : label}</button>
    </div>
  )
}

export function useOperation() {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const pending = useRef(false)

  async function run(action: () => Promise<unknown>, done?: () => void) {
    if (pending.current) return
    pending.current = true
    setBusy(true)
    setError('')
    try {
      await action()
      done?.()
    } catch (failure) {
      setError(errorMessage(failure))
    } finally {
      pending.current = false
      setBusy(false)
    }
  }
  return { busy, error, run }
}

type Loader<T> = (signal: AbortSignal) => Promise<T>

export function useResource<T>(load: Loader<T>) {
  const [result, setResult] = useState<{ load: Loader<T>; data?: T; error: string; unavailable?: boolean }>()
  const [version, setVersion] = useState(0)
  const [finishedVersion, setFinishedVersion] = useState(-1)

  useEffect(() => {
    const request = new AbortController()
    async function fetchData() {
      try {
        const data = await load(request.signal)
        if (!request.signal.aborted) setResult({ load, data, error: '' })
      } catch (error) {
        if (!request.signal.aborted) setResult({ load, error: errorMessage(error), unavailable: error instanceof ApiUnavailableError })
      } finally {
        if (!request.signal.aborted) setFinishedVersion(version)
      }
    }
    void fetchData()
    return () => request.abort()
  }, [load, version])

  const loading = result?.load !== load || finishedVersion !== version
  return {
    data: loading ? undefined : result?.data,
    error: loading ? '' : result?.error ?? '',
    unavailable: !loading && result?.unavailable === true,
    loading,
    reload: () => setVersion((previous) => previous + 1),
  }
}

export function usePage<T>(path: string, initialFilters: Record<string, string> = {}, pageKey = 'page') {
  const [filters, setFilters] = useState(initialFilters)
  const [page, setPage] = useState(1)
  const [pageSize, setPageSize] = useState(10)
  const load = useCallback(
    (signal: AbortSignal) => api<Page<T>>(path, { query: { ...filters, [pageKey]: page, pageSize }, signal }),
    [path, filters, page, pageSize, pageKey],
  )
  const resource = useResource(load)
  const last = Math.max(1, Math.ceil((resource.data?.total ?? 0) / pageSize))
  useEffect(() => {
    if (resource.data && page > last) setPage(last)
  }, [resource.data, page, last])

  return {
    ...resource,
    page,
    pageSize,
    setPage,
    setPageSize: (size: number) => { setPageSize(size); setPage(1) },
    filter: (next: Record<string, string>) => { setFilters(next); setPage(1) },
  }
}

export function PageState({ loading, error, reload, total }: {
  loading: boolean; error: string; reload: () => void; total?: number
}) {
  if (loading) return <p className="loading" role="status">正在加载…</p>
  if (error) return <ErrorNotice message={error} retry={reload} />
  if (!total) return <Empty />
  return null
}

export function Pagination({ page, pageSize, total, setPage, setPageSize }: {
  page: number; pageSize: number; total: number; setPage: (page: number) => void; setPageSize: (size: number) => void
}) {
  const last = Math.max(1, Math.ceil(total / pageSize))
  return (
    <div className="pagination">
      <span>共 {total} 条</span>
      <select aria-label="每页条数" value={pageSize} onChange={(event) => setPageSize(Number(event.target.value))}>
        {[10, 20, 50].map((size) => <option key={size} value={size}>每页 {size} 条</option>)}
      </select>
      <button type="button" className="icon-button" aria-label="上一页" disabled={page <= 1} onClick={() => setPage(page - 1)}><ChevronLeft size={18} /></button>
      <span>{page} / {last}</span>
      <button type="button" className="icon-button" aria-label="下一页" disabled={page >= last} onClick={() => setPage(page + 1)}><ChevronRight size={18} /></button>
    </div>
  )
}
