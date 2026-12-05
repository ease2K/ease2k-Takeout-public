import { useState } from 'react'
import { api } from '../api'
import type { Id } from '../api'
import { dateText, ErrorNotice, PageState, Pagination, useOperation, usePage, useResource } from '../ui'

type Message = {
  id: Id
  content: string
  createTime?: string
  type: number
  orderId?: Id
  details?: unknown
}
const messageTypes: Record<number, string> = { 1: '待接单', 2: '加急待接单', 3: '待派送', 4: '催单', 5: '今日数据' }
const countUnread = (signal: AbortSignal) => api<number>('/messages/countUnread', { signal })

function orderId(message: Message) {
  if (message.orderId) return message.orderId
  try {
    const details = typeof message.details === 'string' ? JSON.parse(message.details) : message.details
    return typeof details?.orderId === 'number' || typeof details?.orderId === 'string' ? details.orderId : undefined
  } catch {
    return undefined
  }
}

export default function Notifications() {
  const [status, setStatus] = useState('1')
  const list = usePage<Message>('/messages/page', { status: '1' }, 'pageNum')
  const unread = useResource(countUnread)
  const operation = useOperation()
  function refresh() { list.reload(); unread.reload() }

  return (
    <section className="panel">
      <div className="tabs tabs-toolbar">
        <div>
          {[['1', '未读'], ['2', '已读']].map(([value, label]) => <button key={value} type="button" aria-pressed={status === value} onClick={() => { setStatus(value); list.filter({ status: value }) }}>
            {label}{value === '1' && unread.data != null && <small>{unread.data}</small>}
          </button>)}
        </div>
        {status === '1' && list.data?.records.length ? <button type="button" className="text-button" disabled={operation.busy}
          onClick={() => { void operation.run(() => api('/messages/batch', { method: 'PUT', body: list.data!.records.map((row) => row.id) }), refresh) }}>
          将本页标为已读
        </button> : null}
      </div>
      <ErrorNotice message={operation.error} />
      {list.data?.records.length ? <ul className="messages">
        {list.data.records.map((row) => {
          const order = orderId(row)
          return <li key={row.id}>
            <div><strong>{messageTypes[row.type] ?? '通知'}</strong><p>{row.content}</p></div>
            <div className="message-actions">
              <time className="muted">{dateText(row.createTime)}</time>
              {row.type !== 5 && <a href={order ? `#/order?orderId=${encodeURIComponent(order)}` : `#/order?status=${row.type === 3 ? 3 : 2}`}>查看订单</a>}
              {status === '1' && <button type="button" className="text-button" disabled={operation.busy} onClick={() => {
                void operation.run(() => api(`/messages/${encodeURIComponent(row.id)}`, { method: 'PUT' }), refresh)
              }}>标为已读</button>}
            </div>
          </li>
        })}
      </ul> : null}
      <PageState {...list} total={list.data?.total} />
      {list.data && <Pagination {...list} total={list.data.total} />}
    </section>
  )
}
