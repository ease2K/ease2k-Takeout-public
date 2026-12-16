import { useCallback, useId, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { Search, SlidersHorizontal } from 'lucide-react'
import { api } from '../api'
import type { Id, Order } from '../api'
import { Confirm, dateText, ErrorNotice, Field, FormActions, Modal, money, orderStatuses, PageState, Pagination, Status, Table, useOperation, usePage, useResource } from '../ui'

// 按事件语义展示，拒单与普通取消对应相同的订单终态。
const eventLabels: Record<string, string> = {
  ORDER_CREATED: '提交订单', ORDER_PAID: '支付成功', ORDER_CONFIRMED: '商家接单',
  ORDER_DELIVERING: '开始派送', ORDER_COMPLETED: '订单完成', ORDER_REJECTED: '商家拒单', ORDER_CANCELLED: '订单取消',
}

const actions = {
  confirm: '接单',
  rejection: '拒单',
  delivery: '派送',
  complete: '完成',
  cancel: '取消',
}

type Action = keyof typeof actions
type OrderAction = { action: Action; row: Order }

const statusActions: Record<number, Action[]> = {
  1: ['cancel'],
  2: ['confirm', 'rejection'],
  3: ['delivery', 'cancel'],
  4: ['complete', 'cancel'],
}

const mobileActions: Partial<Record<number, Action>> = { 2: 'confirm', 3: 'delivery', 4: 'complete' }
const loadCounts = (signal: AbortSignal) => api<{ toBeConfirmed: number; confirmed: number; deliveryInProgress: number }>('/order/statistics', { signal })
const emptyFilters = { number: '', phone: '', beginTime: '', endTime: '' }

function orderStatus(status: number) {
  return orderStatuses[status as keyof typeof orderStatuses] ?? '未知状态'
}

function orderDate(value: string) {
  return value ? value.replace('T', ' ') + ':00' : ''
}

function orderQuery(filters: typeof emptyFilters, status: string) {
  return { ...filters, beginTime: orderDate(filters.beginTime), endTime: orderDate(filters.endTime), status }
}

export function OrderStatus({ status }: { status: number }) {
  return <Status active={status === 5} pending={status === 2 || status === 3}>{orderStatus(status)}</Status>
}

export function OrderCards({ rows, actions }: { rows: Order[]; actions: (row: Order) => ReactNode }) {
  return (
    <ul className="order-cards" aria-label="订单列表">
      {rows.map((row) => <li key={row.id}>
        <div className="order-card-heading"><strong>{row.number}</strong><OrderStatus status={row.status} /></div>
        <div className="order-card-footer">
          <strong aria-label="实收金额">{money(row.amount)}</strong>
          <div className="row-actions">{actions(row)}</div>
        </div>
      </li>)}
    </ul>
  )
}

export function Orders({ initialStatus, initialOrderId }: { initialStatus: string; initialOrderId?: Id }) {
  const [status, setStatus] = useState(initialStatus)
  const [detailsId, setDetailsId] = useState(initialOrderId)
  const [pending, setPending] = useState<OrderAction>()
  const [filters, setFilters] = useState(emptyFilters)
  const [draft, setDraft] = useState(emptyFilters)
  const [filterOpen, setFilterOpen] = useState(false)
  const counts = useResource(loadCounts)
  const list = usePage<Order>('/order/conditionSearch', { status: initialStatus })
  const [dateError, setDateError] = useState('')
  const extraFiltersId = useId()

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (draft.beginTime && draft.endTime && draft.beginTime > draft.endTime) {
      setDateError('结束时间须晚于开始时间。')
      return
    }
    setDateError('')
    const next = { ...draft, number: draft.number.trim(), phone: draft.phone.trim() }
    setFilters(next)
    setDraft(next)
    list.filter(orderQuery(next, status))
    setFilterOpen(false)
  }

  function reset(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setDraft(emptyFilters)
    setFilters(emptyFilters)
    setDateError('')
    list.filter({ status })
  }

  function toggleFilters() {
    if (filterOpen) {
      setDraft({ ...filters, number: draft.number })
      setDateError('')
    }
    setFilterOpen(!filterOpen)
  }

  function finishAction() {
    setPending(undefined)
    setDetailsId(undefined)
    list.reload()
    counts.reload()
  }

  const countMap: Record<string, number | undefined> = {
    2: counts.data?.toBeConfirmed,
    3: counts.data?.confirmed,
    4: counts.data?.deliveryInProgress,
  }
  const filterCount = Number(Boolean(filters.phone)) + Number(Boolean(filters.beginTime || filters.endTime))

  return (
    <section className="panel order-list">
      <div className="tabs order-tabs" aria-label="订单状态">
        {[['', '全部订单'], ...Object.entries(orderStatuses)].map(([value, label]) => (
          <button key={value} type="button" aria-pressed={status === value} onClick={() => { setStatus(value); list.filter(orderQuery(filters, value)) }}>
            {label}{countMap[value] != null && <small>{countMap[value]}</small>}
          </button>
        ))}
      </div>
      <div className="toolbar">
        <form className={`filters order-filters${filterOpen ? ' filters-open' : ''}`} onSubmit={search} onReset={reset}>
          <Field label="订单号"><input name="number" value={draft.number} onChange={(event) => setDraft({ ...draft, number: event.target.value })} placeholder="输入订单号" /></Field>
          <button className="button order-filter-toggle" type="button" aria-expanded={filterOpen} aria-controls={extraFiltersId} onClick={toggleFilters}>
            <SlidersHorizontal size={16} />筛选{filterCount > 0 && <small>{filterCount}</small>}
          </button>
          <div id={extraFiltersId} className="order-extra-filters">
            <Field label="手机号"><input name="phone" type="tel" value={draft.phone} onChange={(event) => setDraft({ ...draft, phone: event.target.value })} placeholder="输入手机号" /></Field>
            <Field label="开始时间"><input name="beginTime" type="datetime-local" value={draft.beginTime} onChange={(event) => setDraft({ ...draft, beginTime: event.target.value })} /></Field>
            <Field label="结束时间"><input name="endTime" type="datetime-local" value={draft.endTime} onChange={(event) => setDraft({ ...draft, endTime: event.target.value })} /></Field>
          </div>
          <button className="button order-search"><Search size={16} />查询</button>
          <button type="reset" className="text-button order-reset">重置</button>
        </form>
      </div>
      <ErrorNotice message={dateError} />
      <Table headers={['订单号', '订单状态', '收货人', '手机号', '下单时间', '实收金额', '操作']}>
        {list.data?.records.map((row) => <tr key={row.id}>
          <td><strong>{row.number}</strong></td><td><OrderStatus status={row.status} /></td>
          <td>{row.consignee || '—'}</td><td>{row.phone || '—'}</td><td>{dateText(row.orderTime)}</td><td>{money(row.amount)}</td>
          <td><div className="row-actions">
            <button className="text-button" type="button" onClick={() => setDetailsId(row.id)}>查看</button>
            <OrderButtons row={row} onAction={setPending} />
          </div></td>
        </tr>)}
      </Table>
      {!!list.data?.records.length && <OrderCards rows={list.data.records} actions={(row) => {
        const action = mobileActions[row.status]
        return <>
          <button className="text-button" type="button" onClick={() => setDetailsId(row.id)}>查看详情</button>
          {action && <button className="button primary" type="button" onClick={() => setPending({ action, row })}>{actions[action]}</button>}
        </>
      }} />}
      <PageState {...list} total={list.data?.total} />
      {list.data && <Pagination {...list} total={list.data.total} />}
      {detailsId != null && <OrderDetails id={detailsId} onClose={() => setDetailsId(undefined)} onAction={setPending} />}
      {pending && <OrderConfirmation {...pending} onClose={() => setPending(undefined)} onDone={finishAction} />}
    </section>
  )
}

function OrderButtons({ row, onAction }: { row: Order; onAction: (pending: OrderAction) => void }) {
  return (statusActions[row.status] ?? []).map((action) => (
    <button key={action} type="button" className={`text-button ${['cancel', 'rejection'].includes(action) ? 'danger' : ''}`} onClick={() => onAction({ action, row })}>{actions[action]}</button>
  ))
}

function OrderDetails({ id, onClose, onAction }: { id: Id; onClose: () => void; onAction: (pending: OrderAction) => void }) {
  const load = useCallback((signal: AbortSignal) => api<Order>(`/order/details/${encodeURIComponent(id)}`, { signal }), [id])
  // 订单明细与状态时间线分开请求，历史服务暂不可用时仍可查看订单。
  const loadTimeline = useCallback((signal: AbortSignal) => api<{ eventType: string; occurredAt: string }[]>(`/order/timeline/${encodeURIComponent(id)}`, { signal }), [id])
  const details = useResource(load)
  const timeline = useResource(loadTimeline)
  const row = details.data
  return (
    <Modal title="订单详情" onClose={onClose}>
      <div className="form">
        {details.loading && <p role="status">正在加载…</p>}
        <ErrorNotice message={details.error} retry={details.reload} />
        {row && <>
          <dl className="detail-grid">
            <div><dt>订单号</dt><dd>{row.number}</dd></div>
            <div><dt>状态</dt><dd>{orderStatus(row.status)}</dd></div>
            <div><dt>收货人</dt><dd>{row.consignee || '—'}</dd></div>
            <div><dt>手机号</dt><dd>{row.phone || '—'}</dd></div>
            <div><dt>下单时间</dt><dd>{dateText(row.orderTime)}</dd></div>
            <div><dt>预计送达</dt><dd>{dateText(row.estimatedDeliveryTime)}</dd></div>
            <div><dt>支付时间</dt><dd>{dateText(row.checkoutTime)}</dd></div>
            <div><dt>送达时间</dt><dd>{dateText(row.deliveryTime)}</dd></div>
            <div><dt>配送地址</dt><dd>{row.address || '—'}</dd></div>
            <div><dt>餐具</dt><dd>{row.tablewareStatus === 1 ? '按餐量提供' : row.tablewareNumber ?? '—'}</dd></div>
            <div><dt>备注</dt><dd>{row.remark || '—'}</dd></div>
            {row.cancelReason && <div><dt>取消原因</dt><dd>{row.cancelReason}</dd></div>}
            {row.rejectionReason && <div><dt>拒单原因</dt><dd>{row.rejectionReason}</dd></div>}
          </dl>
          {row.orderDetailList?.length ? <Table headers={['菜品或套餐', '数量', '单价']}>
            {row.orderDetailList.map((item) => <tr key={item.id}><td>{item.name}{item.dishFlavor && <small className="muted"> {item.dishFlavor}</small>}</td><td>{item.number}</td><td>{money(item.amount)}</td></tr>)}
          </Table> : row.orderDishes && <p>{row.orderDishes}</p>}
          {timeline.data?.length ? <>
            <h3>订单进度</h3>
            <ol>{timeline.data.map((event) => <li key={event.eventType}>
              {eventLabels[event.eventType] ?? '状态更新'} · <time>{dateText(event.occurredAt)}</time>
            </li>)}</ol>
          </> : null}
          <div className="section-heading"><span>打包费 {money(row.packAmount)}</span><strong>实收 {money(row.amount)}</strong></div>
          <div className="row-actions"><OrderButtons row={row} onAction={onAction} /></div>
        </>}
      </div>
    </Modal>
  )
}

function OrderConfirmation({ row, action, onClose, onDone }: OrderAction & { onClose: () => void; onDone: () => void }) {
  const operation = useOperation()
  const label = actions[action]
  if (action !== 'cancel' && action !== 'rejection') {
    const delivery = action === 'delivery' || action === 'complete'
    return <Confirm
      title={`${label}订单`}
      detail={`确认${label}订单 ${row.number}？`}
      action={() => api(`/order/${action}${delivery ? '/' + encodeURIComponent(row.id) : ''}`, { method: 'PUT', body: delivery ? undefined : { id: row.id } })}
      onClose={onClose}
      onDone={onDone}
    />
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const reason = String(new FormData(event.currentTarget).get('reason')).trim()
    void operation.run(async () => {
      if (!reason) throw new Error(`请输入${label}原因。`)
      await api(`/order/${action}`, { method: 'PUT', body: { id: row.id, [action === 'cancel' ? 'cancelReason' : 'rejectionReason']: reason } })
    }, onDone)
  }

  return (
    <Modal title={`${label}订单`} onClose={onClose} busy={operation.busy}>
      <form className="form" onSubmit={submit}>
        <p>订单 {row.number}</p>
        <Field label={`${label}原因`}><textarea name="reason" required rows={3} maxLength={255} disabled={operation.busy} /></Field>
        <ErrorNotice message={operation.error} />
        <FormActions onClose={onClose} busy={operation.busy} label={`确认${label}`} />
      </form>
    </Modal>
  )
}
