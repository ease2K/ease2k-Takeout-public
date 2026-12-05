import { useCallback, useId, useState } from 'react'
import type { FormEvent } from 'react'
import { Plus, Search } from 'lucide-react'
import { api } from '../api'
import type { Employee, Id } from '../api'
import { Confirm, dateText, ErrorNotice, Field, FormActions, Modal, MoreActions, PageState, Pagination, Status, Table, useOperation, usePage, useResource } from '../ui'

export function Employees({ currentUsername }: { currentUsername: string }) {
  const list = usePage<Employee>('/employee/page')
  const [pendingAction, setPendingAction] = useState<{ employee: Employee; kind: 'status' | 'delete' } | null>(null)
  const [name, setName] = useState('')
  const isAdmin = currentUsername?.toLowerCase() === 'admin'
  const employee = pendingAction?.employee
  const deleting = pendingAction?.kind === 'delete'
  const statusAction = employee?.status === 1 ? '禁用' : '启用'

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    list.filter({ name: name.trim() })
  }

  return (
    <section className="panel directory-list">
      <div className="toolbar">
        <form className="filters" onSubmit={search}>
          <Field label="员工姓名"><input value={name} onChange={(event) => setName(event.target.value)} placeholder="输入姓名搜索" /></Field>
          <button className="button"><Search size={16} />查询</button>
          <button type="button" className="text-button" onClick={() => { setName(''); list.filter({}) }}>重置</button>
        </form>
        <a className="button primary" href="#/employee/add"><Plus size={18} />新增员工</a>
      </div>
      <Table headers={['员工姓名', '账号', '手机号', '账号状态', '最后修改', '操作']}>
        {list.data?.records.map((row) => (
          <tr key={row.id}>
            <td><strong>{row.name}</strong></td><td>{row.username}</td><td>{row.phone || '—'}</td>
            <td><Status active={row.status === 1}>{row.status === 1 ? '已启用' : '已禁用'}</Status></td>
            <td>{dateText(row.updateTime)}</td>
            <td><div className="row-actions">
              {row.username?.toLowerCase() === 'admin' ? <span className="muted">—</span> : <>
                <a href={`#/employee/add?id=${encodeURIComponent(row.id)}`}>编辑</a>
                <MoreActions name={row.name} actions={[
                  { label: row.status === 1 ? '禁用' : '启用', danger: row.status === 1, run: () => setPendingAction({ employee: row, kind: 'status' }) },
                  ...(isAdmin ? [{ label: '删除', danger: true, run: () => setPendingAction({ employee: row, kind: 'delete' }) }] : []),
                ]} />
              </>}
            </div></td>
          </tr>
        ))}
      </Table>
      <PageState {...list} total={list.data?.total} />
      {list.data && <Pagination {...list} total={list.data.total} />}
      {employee && (
        <Confirm
          title={deleting ? '删除员工' : `${statusAction}员工账号`}
          detail={deleting ? `确认永久删除员工「${employee.name}」？删除后无法恢复。` : `确认${statusAction}「${employee.name}」的账号？`}
          action={() => deleting
            ? api(`/employee/${encodeURIComponent(employee.id)}`, { method: 'DELETE' })
            : api(`/employee/status/${employee.status === 1 ? 0 : 1}`, { method: 'POST', query: { id: employee.id } })}
          onClose={() => setPendingAction(null)}
          onDone={() => { setPendingAction(null); list.reload() }}
        />
      )}
    </section>
  )
}

export function EmployeeEditor({ id }: { id?: Id }) {
  const load = useCallback(
    (signal: AbortSignal) => id ? api<Employee>(`/employee/${encodeURIComponent(id)}`, { signal }) : Promise.resolve(null),
    [id],
  )
  const employee = useResource(load)

  return (
    <section className="panel editor employee-editor">
      <a className="back-link" href="#/employee">返回员工列表</a>
      {employee.loading ? <p role="status">正在加载…</p> : employee.error ? (
        <ErrorNotice message={employee.error} retry={employee.reload} />
      ) : (
        <EmployeeForm employee={employee.data} />
      )}
    </section>
  )
}

function EmployeeForm({ employee }: { employee?: Employee | null }) {
  const operation = useOperation()
  const [keepAdding, setKeepAdding] = useState(false)
  const [notice, setNotice] = useState('')

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const values = new FormData(form)
    const name = String(values.get('name')).trim()
    const username = String(values.get('username')).trim()
    const phone = String(values.get('phone')).trim()
    const idNumber = String(values.get('idNumber')).trim().toUpperCase()
    const sex = String(values.get('sex'))
    setNotice('')
    void operation.run(async () => {
      if (!name) throw new Error('请输入员工姓名。')
      if (!/^[\w-]{3,20}$/.test(username)) throw new Error('账号须为 3 至 20 位字母、数字、下划线或连字符。')
      if (!/^1\d{10}$/.test(phone)) throw new Error('请输入正确的 11 位手机号。')
      if (!/^(?:\d{15}|\d{17}[\dX])$/.test(idNumber)) throw new Error('请输入正确的身份证号。')
      await api('/employee', { method: employee ? 'PUT' : 'POST', body: { id: employee?.id, name, username, phone, idNumber, sex } })
    }, () => {
      if (keepAdding) {
        form.reset()
        setNotice('员工已新增。')
      } else window.location.hash = '/employee'
    })
  }

  return (
    <form onSubmit={submit} className="form">
      <fieldset disabled={operation.busy}>
        <div className="field-grid">
          <Field label="员工姓名"><input name="name" required maxLength={20} defaultValue={employee?.name} /></Field>
          <Field label="员工账号"><input name="username" autoComplete="off" required maxLength={20} defaultValue={employee?.username} /></Field>
          <Field label="手机号"><input name="phone" type="tel" required maxLength={11} defaultValue={employee?.phone} /></Field>
          <Field label="性别"><select name="sex" defaultValue={String(employee?.sex) === '0' ? '0' : '1'}><option value="1">男</option><option value="0">女</option></select></Field>
          <Field label="身份证号"><input name="idNumber" autoComplete="off" required maxLength={18} defaultValue={employee?.idNumber} /></Field>
        </div>
        {!employee && <label className="checkbox"><input type="checkbox" checked={keepAdding} onChange={(event) => setKeepAdding(event.target.checked)} />保存后继续添加</label>}
      </fieldset>
      <ErrorNotice message={operation.error} />
      {notice && <p role="status" className="success-text">{notice}</p>}
      <FormActions onClose={() => { window.location.hash = '/employee' }} busy={operation.busy} />
    </form>
  )
}

const passwordRequirements = '新密码必须包含数字、大写英文字母、小写英文字母和英文标点或符号（如 !、@、#、_）'
const passwordSpecialCharacter = /[\x21-\x2F\x3A-\x40\x5B-\x60\x7B-\x7E]/

export function PasswordEditor({ id, onClose, onDone }: { id: Id; onClose: () => void; onDone: () => void }) {
  const operation = useOperation()
  const requirementsId = useId()
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    const oldPassword = String(values.get('oldPassword'))
    const newPassword = String(values.get('newPassword'))
    void operation.run(async () => {
      if (!/[0-9]/.test(newPassword) || !/[A-Z]/.test(newPassword)
        || !/[a-z]/.test(newPassword) || !passwordSpecialCharacter.test(newPassword)) {
        throw new Error(passwordRequirements)
      }
      if (newPassword !== values.get('verifyPassword')) throw new Error('两次输入的新密码不一致。')
      await api('/employee/editPassword', { method: 'PUT', body: { empId: id, oldPassword, newPassword } })
    }, onDone)
  }

  return (
    <Modal title="修改密码" onClose={onClose} busy={operation.busy}>
      <form className="form" onSubmit={submit}>
        <fieldset disabled={operation.busy}>
          <Field label="当前密码"><input type="password" name="oldPassword" autoComplete="current-password" required /></Field>
          <Field label="新密码"><input type="password" name="newPassword" autoComplete="new-password" minLength={6} aria-describedby={requirementsId} required /></Field>
          <p id={requirementsId} className="muted">至少 6 个字符。{passwordRequirements}。</p>
          <Field label="确认新密码"><input type="password" name="verifyPassword" autoComplete="new-password" minLength={6} required /></Field>
        </fieldset>
        <ErrorNotice message={operation.error} />
        <FormActions onClose={onClose} busy={operation.busy} />
      </form>
    </Modal>
  )
}
