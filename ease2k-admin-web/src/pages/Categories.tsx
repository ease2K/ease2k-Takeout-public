import { useState } from 'react'
import type { FormEvent } from 'react'
import { Plus, Search } from 'lucide-react'
import { api } from '../api'
import type { Category } from '../api'
import { categoryTypes, Confirm, dateText, ErrorNotice, Field, FormActions, Modal, MoreActions, PageState, Pagination, Status, Table, useOperation, usePage } from '../ui'

export default function Categories() {
  const list = usePage<Category>('/category/page')
  const [editing, setEditing] = useState<Category | 'new'>()
  const [pending, setPending] = useState<{ row: Category; remove: boolean }>()

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    list.filter({ name: String(values.get('name')).trim(), type: String(values.get('type')) })
  }

  return (
    <section className="panel directory-list">
      <div className="toolbar">
        <form className="filters" onSubmit={search} onReset={() => list.filter({})}>
          <Field label="分类名称"><input name="name" placeholder="输入分类名称" /></Field>
          <Field label="分类类型"><select name="type"><option value="">全部类型</option><option value="1">菜品分类</option><option value="2">套餐分类</option></select></Field>
          <button className="button"><Search size={16} />查询</button>
          <button type="reset" className="text-button">重置</button>
        </form>
        <button type="button" className="button primary" onClick={() => setEditing('new')}><Plus size={18} />新增分类</button>
      </div>
      <Table headers={['分类名称', '类型', '排序', '状态', '最后修改', '操作']}>
        {list.data?.records.map((row) => (
          <tr key={row.id}>
            <td><strong>{row.name}</strong></td><td>{categoryTypes[row.type as keyof typeof categoryTypes] ?? '—'}</td><td>{row.sort}</td>
            <td><Status active={row.status === 1}>{row.status === 1 ? '已启用' : '已禁用'}</Status></td>
            <td>{dateText(row.updateTime)}</td>
            <td><div className="row-actions">
              <button type="button" className="text-button" onClick={() => setEditing(row)}>编辑</button>
              <MoreActions name={row.name} actions={[
                { label: row.status === 1 ? '禁用' : '启用', danger: row.status === 1, run: () => setPending({ row, remove: false }) },
                { label: '删除', danger: true, run: () => setPending({ row, remove: true }) },
              ]} />
            </div></td>
          </tr>
        ))}
      </Table>
      <PageState {...list} total={list.data?.total} />
      {list.data && <Pagination {...list} total={list.data.total} />}
      {editing && <CategoryEditor category={editing === 'new' ? undefined : editing} onClose={() => setEditing(undefined)} onDone={() => { setEditing(undefined); list.reload() }} />}
      {pending && <Confirm
        title={pending.remove ? '删除分类' : `${pending.row.status === 1 ? '禁用' : '启用'}分类`}
        detail={`确认${pending.remove ? '删除' : pending.row.status === 1 ? '禁用' : '启用'}「${pending.row.name}」？`}
        action={() => pending.remove
          ? api('/category', { method: 'DELETE', query: { id: pending.row.id } })
          : api(`/category/status/${pending.row.status === 1 ? 0 : 1}`, { method: 'POST', query: { id: pending.row.id } })}
        onClose={() => setPending(undefined)}
        onDone={() => { setPending(undefined); list.reload() }}
      />}
    </section>
  )
}

function CategoryEditor({ category, onClose, onDone }: {
  category?: Category; onClose: () => void; onDone: () => void
}) {
  const operation = useOperation()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    const name = String(values.get('name')).trim()
    const type = Number(values.get('type'))
    const sort = Number(values.get('sort'))
    void operation.run(async () => {
      if (!name) throw new Error('请输入分类名称。')
      await api('/category', { method: category ? 'PUT' : 'POST', body: { id: category?.id, name, type, sort } })
    }, onDone)
  }
  return (
    <Modal title={category ? '编辑分类' : '新增分类'} onClose={onClose} busy={operation.busy}>
      <form className="form" onSubmit={submit}>
        <fieldset disabled={operation.busy}>
          <Field label="分类名称"><input name="name" required maxLength={20} defaultValue={category?.name} /></Field>
          <Field label="分类类型"><select name="type" defaultValue={category?.type ?? 1}><option value="1">菜品分类</option><option value="2">套餐分类</option></select></Field>
          <Field label="排序"><input name="sort" type="number" required min="0" max="2147483647" defaultValue={category?.sort ?? 1} /></Field>
        </fieldset>
        <ErrorNotice message={operation.error} />
        <FormActions onClose={onClose} busy={operation.busy} />
      </form>
    </Modal>
  )
}
