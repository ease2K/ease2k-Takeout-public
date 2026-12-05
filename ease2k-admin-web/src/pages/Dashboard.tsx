import { useState } from 'react'
import type { ReactNode } from 'react'
import { ArrowUpRight, Boxes, ClipboardList, CookingPot, Package, Store, Users } from 'lucide-react'
import { api } from '../api'
import { dateText, Empty, ErrorNotice, money, orderStatuses, Table, useResource } from '../ui'
import type { Order, Page } from '../api'
import { OrderCards, OrderStatus } from './Orders'

type BusinessData = { turnover: number; validOrderCount: number; orderCompletionRate: number; unitPrice: number; newUsers: number }
type OrderOverview = { allOrders: number; cancelledOrders: number; completedOrders: number; deliveredOrders: number; waitingOrders: number }
type ProductOverview = { sold: number; discontinued: number }

const loadBusiness = (signal: AbortSignal) => api<BusinessData>('/workspace/businessData', { signal })
const loadOrderSummary = (signal: AbortSignal) => api<OrderOverview>('/workspace/overviewOrders', { signal })
const loadDishes = (signal: AbortSignal) => api<ProductOverview>('/workspace/overviewDishes', { signal })
const loadSetmeals = (signal: AbortSignal) => api<ProductOverview>('/workspace/overviewSetmeals', { signal })
const loadWaiting = (signal: AbortSignal) => api<Page<Order>>('/order/conditionSearch', { query: { page: 1, pageSize: 5, status: 2 }, signal })
const loadDelivering = (signal: AbortSignal) => api<Page<Order>>('/order/conditionSearch', { query: { page: 1, pageSize: 5, status: 3 }, signal })

const date = new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' })

function Snapshot({ loading, error, reload, children }: {
  loading: boolean; error: string; reload: () => void; children: ReactNode
}) {
  if (error) return <ErrorNotice message={error} retry={reload} />
  if (loading) return <p className="loading" role="status">正在加载…</p>
  return children
}

export default function Dashboard({ name }: { name: string }) {
  const [status, setStatus] = useState(2)
  const business = useResource(loadBusiness)
  const orders = useResource(loadOrderSummary)
  const dishes = useResource(loadDishes)
  const setmeals = useResource(loadSetmeals)
  const waiting = useResource(loadWaiting)
  const delivering = useResource(loadDelivering)
  const queues = [
    { status: 2 as const, summaryCount: orders.data?.waitingOrders, ...waiting },
    { status: 3 as const, summaryCount: orders.data?.deliveredOrders, ...delivering },
  ].filter((queue) => !queue.unavailable)
  const selected = queues.find((queue) => queue.status === status) ?? queues[0]
  const unavailable = [
    queues.length === 0 && orders.unavailable ? '订单' : '',
    queues.length === 0 && !orders.unavailable ? '待处理订单' : '',
    queues.length > 0 && orders.unavailable ? '订单总览' : '',
    business.unavailable ? '今日运营' : '',
    dishes.unavailable ? '菜品总览' : '',
    setmeals.unavailable ? '套餐总览' : '',
  ].filter(Boolean)
  const data = business.data
  const today = new Date()

  function orderLink(row: Order, status: number) {
    return <a href={`#/order?status=${status}&orderId=${encodeURIComponent(row.id)}`}>查看详情</a>
  }

  return (
    <div className="dashboard">
      <div className="dashboard-meta"><p>{name}，你好</p><time dateTime={today.toISOString()}>{date.format(today)}</time></div>
      <div className="dashboard-primary">
        {selected && (
          <section className="panel dashboard-queue">
            <div className="toolbar">
              <div className="section-heading"><h2><ClipboardList size={20} aria-hidden="true" />待处理订单</h2></div>
              <a className="text-button" href={`#/order?status=${selected.status}`}>查看全部<ArrowUpRight size={16} aria-hidden="true" /></a>
            </div>
            <div className="tabs" aria-label="待处理订单类型">
              {queues.map((queue) => {
                const count = queue.data?.total ?? queue.summaryCount
                return (
                  <button key={queue.status} type="button" aria-pressed={queue === selected} onClick={() => setStatus(queue.status)}>
                    {orderStatuses[queue.status]}{count != null && <small>{count}</small>}
                  </button>
                )
              })}
            </div>
            <Snapshot {...selected}>
              {selected.data?.records.length ? <>
                <Table headers={['订单号', '状态', '收货人', '下单时间', '实收金额', '操作']}>
                  {selected.data.records.map((row) => <tr key={row.id}>
                    <td><strong>{row.number}</strong></td><td><OrderStatus status={row.status} /></td>
                    <td>{row.consignee || '—'}</td><td>{dateText(row.orderTime)}</td><td><strong>{money(row.amount)}</strong></td>
                    <td>{orderLink(row, selected.status)}</td>
                  </tr>)}
                </Table>
                <OrderCards rows={selected.data.records} actions={(row) => orderLink(row, selected.status)} />
              </> : <Empty text={`暂无${orderStatuses[selected.status]}订单`} />}
            </Snapshot>
          </section>
        )}
        {!business.unavailable && (
          <section className="panel overview dashboard-business">
            <div className="section-heading"><h2><Store size={20} aria-hidden="true" />今日运营</h2><a className="text-button" href="#/statistics">数据统计<ArrowUpRight size={14} aria-hidden="true" /></a></div>
            <Snapshot {...business}>
              <dl className="metrics">
                <div><dt>营业额</dt><dd>{money(data?.turnover)}</dd></div>
                <div><dt>有效订单</dt><dd>{data?.validOrderCount ?? '—'}</dd></div>
                <div><dt>订单完成率</dt><dd>{data?.orderCompletionRate == null ? '—' : (data.orderCompletionRate * 100).toFixed(1) + '%'}</dd></div>
                <div><dt>平均客单价</dt><dd>{money(data?.unitPrice)}</dd></div>
                <div><dt>新增用户</dt><dd>{data?.newUsers ?? '—'}</dd></div>
              </dl>
            </Snapshot>
          </section>
        )}
      </div>
      {unavailable.length > 0 && <p className="dashboard-unavailable" role="status">{unavailable.join('、')}尚未接入。</p>}
      {(!orders.unavailable || !dishes.unavailable || !setmeals.unavailable) && (
        <div className="dashboard-grid">
          {!orders.unavailable && (
            <section className="panel overview">
              <div className="section-heading"><h2><ClipboardList size={19} />订单总览</h2><a className="text-button" href="#/order">管理<ArrowUpRight size={14} /></a></div>
              <Snapshot {...orders}><ul className="counts">
                <li><a href="#/order">全部订单<strong>{orders.data?.allOrders ?? '—'}</strong></a></li>
                {!selected && <>
                  <li>待接单<strong>{orders.data?.waitingOrders ?? '—'}</strong></li>
                  <li>待派送<strong>{orders.data?.deliveredOrders ?? '—'}</strong></li>
                </>}
                <li><a href="#/order?status=5">已完成<strong>{orders.data?.completedOrders ?? '—'}</strong></a></li>
                <li><a href="#/order?status=6">已取消<strong>{orders.data?.cancelledOrders ?? '—'}</strong></a></li>
              </ul></Snapshot>
            </section>
          )}
          {!dishes.unavailable && <ProductSummary kind="dish" resource={dishes} />}
          {!setmeals.unavailable && <ProductSummary kind="setmeal" resource={setmeals} />}
        </div>
      )}
      {!selected && business.unavailable && (
        <nav className="dashboard-links" aria-label="常用入口">
          <a href="#/employee"><Users size={19} aria-hidden="true" />员工管理<ArrowUpRight size={16} aria-hidden="true" /></a>
          <a href="#/category"><Boxes size={19} aria-hidden="true" />分类管理<ArrowUpRight size={16} aria-hidden="true" /></a>
        </nav>
      )}
    </div>
  )
}

function ProductSummary({ kind, resource }: {
  kind: 'dish' | 'setmeal'
  resource: { data?: ProductOverview; loading: boolean; error: string; reload: () => void }
}) {
  const dish = kind === 'dish'
  return (
    <section className="panel overview">
      <div className="section-heading"><h2>{dish ? <CookingPot size={19} /> : <Package size={19} />}{dish ? '菜品总览' : '套餐总览'}</h2><a className="text-button" href={`#/${kind}`}>管理<ArrowUpRight size={14} /></a></div>
      <Snapshot {...resource}><ul className="counts">
        <li>起售<strong>{resource.data?.sold ?? '—'}</strong></li>
        <li>停售<strong>{resource.data?.discontinued ?? '—'}</strong></li>
      </ul></Snapshot>
    </section>
  )
}
