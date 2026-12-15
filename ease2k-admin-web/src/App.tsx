import { useEffect, useState, useSyncExternalStore } from 'react'
import type { FormEvent } from 'react'
import { ArrowRight, Bell, Boxes, ChevronDown, ClipboardList, CookingPot, Eye, EyeOff, History, House, KeyRound, LogOut, Menu, Package, TrendingUp, Users, X } from 'lucide-react'
import { api, errorMessage, readSession, saveSession } from './api'
import type { EmployeeAccess, EmployeePermission, Id, Session } from './api'
import { changes } from './changes'
import { Confirm, ErrorNotice, Field, Modal, Status, useOperation, useResource } from './ui'
import Dashboard from './pages/Dashboard'
import { Employees, EmployeeEditor, PasswordEditor } from './pages/Employees'
import Categories from './pages/Categories'
import { Catalog, ProductEditor } from './pages/Catalog'
import { Orders } from './pages/Orders'
import Reports from './pages/Reports'
import Notifications from './pages/Notifications'
import newOrderSound from './assets/new-order.mp3'
import orderReminderSound from './assets/order-reminder.mp3'

// 登录表单和登录响应的校验提示。
const loginUsernameRequired = '请输入员工账号。'
const loginTokenMissing = '登录接口未返回有效凭证。'

// 导航入口与后端权限代码对应，员工管理仅向内置管理员开放。
type NavItem = { path: string; label: string; icon: typeof House; permission: EmployeePermission | 'ADMIN' }

const navGroups: { label: string; items: NavItem[] }[] = [
  {
    label: '营业',
    items: [
      { path: '/dashboard', label: '工作台', icon: House, permission: 'DASHBOARD' },
      { path: '/order', label: '订单管理', icon: ClipboardList, permission: 'ORDERS' },
    ],
  },
  {
    label: '菜单',
    items: [
      { path: '/category', label: '分类管理', icon: Boxes, permission: 'CATALOG' },
      { path: '/dish', label: '菜品管理', icon: CookingPot, permission: 'CATALOG' },
      { path: '/setmeal', label: '套餐管理', icon: Package, permission: 'CATALOG' },
    ],
  },
  {
    label: '管理',
    items: [
      { path: '/statistics', label: '数据统计', icon: TrendingUp, permission: 'REPORTS' },
      { path: '/employee', label: '员工管理', icon: Users, permission: 'ADMIN' },
      { path: '/inform', label: '通知中心', icon: Bell, permission: 'ORDERS' },
    ],
  },
]
const nav = navGroups.flatMap(({ items }) => items)
const editorRoutes = ['/employee/add', '/dish/add', '/setmeal/add']
const loadStore = (signal: AbortSignal) => api<number>('/shop/status', { signal })

function hasPermission(access: EmployeeAccess, permission: NavItem['permission']) {
  return access.admin || (permission !== 'ADMIN' && access.permissions.includes(permission))
}

function navItem(path: string) {
  const base = editorRoutes.includes(path) ? path.slice(0, -4) : path
  return nav.find((item) => item.path === base)
}

function locationPath() {
  return window.location.hash.startsWith('#/')
    ? window.location.hash.slice(1)
    : window.location.pathname + window.location.search
}

function subscribeLocation(update: () => void) {
  window.addEventListener('hashchange', update)
  window.addEventListener('popstate', update)
  return () => {
    window.removeEventListener('hashchange', update)
    window.removeEventListener('popstate', update)
  }
}

function replaceRoute(path: string) {
  window.history.replaceState(window.history.state, '', `/#${path}`)
  window.dispatchEvent(new Event('hashchange'))
}

export default function App() {
  const [session, setSession] = useState(readSession)
  const [expired, setExpired] = useState(false)
  const location = useSyncExternalStore(subscribeLocation, locationPath)
  const [path, search] = location.split('?')

  useEffect(() => {
    function expireSession() {
      setSession(null)
      setExpired(true)
    }
    window.addEventListener('ease2k-session-expired', expireSession)
    return () => window.removeEventListener('ease2k-session-expired', expireSession)
  }, [])

  useEffect(() => {
    if (!session && path !== '/login') {
      replaceRoute(navItem(path) ? `/login?redirect=${encodeURIComponent(location)}` : '/login')
    }
  }, [session, location, path])

  function login(value: Session) {
    saveSession(value)
    setExpired(false)
    setSession(value)
  }

  function logout() {
    saveSession(null)
    setExpired(false)
    setSession(null)
    replaceRoute('/login')
  }

  if (!session) return <Login onLogin={login} expired={expired} />
  return <SignedIn key={session.token} session={session} path={path} search={search ?? ''} onLogout={logout} />
}

// 登录后读取最新权限，据此筛选导航并限制路由访问。
function SignedIn({ session, path, search, onLogout }: {
  session: Session; path: string; search: string; onLogout: () => void
}) {
  const [access, setAccess] = useState<EmployeeAccess>()
  const [error, setError] = useState('')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let request: AbortController | undefined

    async function refresh() {
      request?.abort()
      const pending = new AbortController()
      request = pending
      try {
        const current = await api<EmployeeAccess>('/employee/me', { signal: pending.signal })
        if (!pending.signal.aborted) {
          setAccess(current)
          setError('')
        }
      } catch (error) {
        if (!pending.signal.aborted) setError(errorMessage(error))
      }
    }

    void refresh()
    window.addEventListener('focus', refresh)
    window.addEventListener('ease2k-access-changed', refresh)
    return () => {
      request?.abort()
      window.removeEventListener('focus', refresh)
      window.removeEventListener('ease2k-access-changed', refresh)
    }
  }, [attempt])

  const home = access ? nav.find((item) => hasPermission(access, item.permission))?.path ?? '/account' : '/account'
  const entry = path === '/' || path === '/login'

  useEffect(() => {
    if (!access || !entry) return
    const redirect = new URLSearchParams(search).get('redirect')
    const item = redirect ? navItem(redirect.split('?')[0]) : undefined
    replaceRoute(item && redirect && hasPermission(access, item.permission) ? redirect : home)
  }, [access, entry, home, search])

  if (!access) return <main className="main-content">
    {error ? <>
      <ErrorNotice message={error} retry={() => { setError(''); setAttempt((value) => value + 1) }} />
      <button className="text-button" onClick={onLogout}>退出登录</button>
    </> : <p role="status">正在加载账号权限…</p>}
  </main>
  if (entry) return null
  return <Admin session={session} access={access} home={home} path={path} search={search} onLogout={onLogout} />
}

function Brand({ name = 'ease2k-Takeout' }: { name?: string }) {
  return <div className="brand"><span className="brand-symbol"><CookingPot aria-hidden="true" /></span><strong>{name}</strong></div>
}

function Login({ onLogin, expired }: { onLogin: (value: Session) => void; expired: boolean }) {
  const [showPassword, setShowPassword] = useState(false)
  const operation = useOperation()

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    void operation.run(async () => {
      const username = String(values.get('username')).trim()
      const password = String(values.get('password'))
      if (!username) throw new Error(loginUsernameRequired)
      const session = await api<Session>('/employee/login', { method: 'POST', body: { username, password } })
      if (!session?.token) throw new Error(loginTokenMissing)
      onLogin(session)
    })
  }

  return (
    <main className="login">
      <div className="login-cover">
        <Brand />
        <div className="login-cover-copy"><h2>店铺管理后台</h2><p>统一处理订单、菜单和员工账号。</p></div>
      </div>
      <div className="login-body">
        <form className="login-form" onSubmit={submit}>
          <div><h1>员工登录</h1><p>使用店铺分配的员工账号登录。</p></div>
          <fieldset disabled={operation.busy}>
            <Field label="员工账号"><input name="username" autoComplete="username" placeholder="输入员工账号" required /></Field>
            <Field label="密码" controlId="login-password"><span className="password-field">
              <input id="login-password" name="password" autoComplete="current-password" type={showPassword ? 'text' : 'password'} placeholder="输入密码" required />
              <button className="icon-button" type="button" onClick={() => setShowPassword(!showPassword)} aria-label={showPassword ? '隐藏密码' : '显示密码'}>{showPassword ? <EyeOff size={18} /> : <Eye size={18} />}</button>
            </span></Field>
          </fieldset>
          <ErrorNotice message={operation.error || (expired ? '登录已过期，请重新登录。' : '')} />
          <button className="button primary login-submit" disabled={operation.busy}>{operation.busy ? '正在登录…' : '登录'}<ArrowRight size={18} /></button>
        </form>
      </div>
    </main>
  )
}

type LiveNotice = { orderId?: Id; type: number; content: string }

function useOrderSocket(token: string) {
  const [notice, setNotice] = useState<LiveNotice>()
  useEffect(() => {
    let socket: WebSocket | undefined
    let timer: number | undefined
    let retryDelay = 1000
    let stopped = false

    function connect() {
      const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
      const connection = new WebSocket(`${protocol}//${window.location.host}/ws/orders`)
      socket = connection
      connection.onopen = () => {
        retryDelay = 1000
        connection.send(token)
      }
      connection.onmessage = ({ data }) => {
        if (stopped) return
        try {
          const value = JSON.parse(data)
          if ([1, 2].includes(value?.type) && typeof value.content === 'string') {
            setNotice(value)
            const sound = new Audio(value.type === 1 ? newOrderSound : orderReminderSound)
            void sound.play().catch(() => {})
          }
        } catch {
          // 忽略格式无效的通知。
        }
      }
      connection.onclose = ({ code }) => {
        if (stopped || code === 1008) return
        timer = window.setTimeout(connect, retryDelay)
        retryDelay = Math.min(retryDelay * 2, 30000)
      }
    }

    timer = window.setTimeout(connect, 0)
    return () => {
      stopped = true
      window.clearTimeout(timer)
      socket?.close()
    }
  }, [token])
  return { notice, dismiss: () => setNotice(undefined) }
}

function OrderAlerts({ token }: { token: string }) {
  const { notice, dismiss } = useOrderSocket(token)
  if (!notice) return null
  return <aside className="live-notice" role="status">
    <div className="section-heading"><strong>{notice.type === 1 ? '有新订单' : '客户催单'}</strong><button className="icon-button" type="button" aria-label="关闭通知" onClick={dismiss}><X size={17} /></button></div>
    <p>{notice.content}</p>
    <a href={notice.orderId ? `#/order?orderId=${encodeURIComponent(notice.orderId)}` : '#/order?status=2'} onClick={dismiss}>查看订单</a>
  </aside>
}

function Admin({ session, access, home, path, search, onLogout }: {
  session: Session; access: EmployeeAccess; home: string; path: string; search: string; onLogout: () => void
}) {
  const [menuOpen, setMenuOpen] = useState(false)
  const [dialog, setDialog] = useState<'password' | 'store' | 'changes'>()
  const logout = useOperation()
  const shop = useResource(loadStore)
  const canManageOrders = hasPermission(access, 'ORDERS')
  const canChangeShop = hasPermission(access, 'SHOP_STATUS')
  const userName = session.name || session.userName
  const params = new URLSearchParams(search)
  const id = params.get('id') ?? undefined
  const base = '/' + path.split('/')[1]
  const item = navItem(path)
  const title = editorRoutes.includes(path)
    ? `${id ? '编辑' : '新增'}${{ '/employee': '员工', '/dish': '菜品', '/setmeal': '套餐' }[base]}`
    : item?.label ?? (path === '/account' ? '账号' : '页面未找到')
  const visibleNav = navGroups
    .map(({ label, items }) => ({ label, items: items.filter(({ permission }) => hasPermission(access, permission)) }))
    .filter(({ items }) => items.length > 0)

  function signOut() {
    void logout.run(async () => {
      try {
        await api('/employee/logout', { method: 'POST' })
      } finally {
        onLogout()
      }
    })
  }

  function page() {
    if (item && !hasPermission(access, item.permission)) {
      return <div className="panel not-found"><p>当前账号没有访问此页面的权限。</p><a href={`#${home}`} className="button primary">返回首页</a></div>
    }
    switch (path) {
      case '/account': return <div className="panel not-found"><p>{canChangeShop && home === '/account'
        ? '可在页面顶部切换店铺营业状态。'
        : home === '/account' ? '当前账号暂无业务权限，请联系管理员。' : '请从导航选择要使用的功能。'}</p></div>
      case '/dashboard': return <Dashboard name={userName} canManageOrders={canManageOrders}
        canManageCatalog={hasPermission(access, 'CATALOG')} canViewReports={hasPermission(access, 'REPORTS')} admin={access.admin} />
      case '/order': return <Orders key={search} initialStatus={params.get('status') ?? ''} initialOrderId={params.get('orderId') ?? undefined} />
      case '/category': return <Categories />
      case '/dish': return <Catalog key="dish" kind="dish" />
      case '/setmeal': return <Catalog key="setmeal" kind="setmeal" />
      case '/dish/add': return <ProductEditor key={`dish:${id ?? ''}`} kind="dish" id={id} />
      case '/setmeal/add': return <ProductEditor key={`setmeal:${id ?? ''}`} kind="setmeal" id={id} />
      case '/statistics': return <Reports />
      case '/employee': return <Employees />
      case '/employee/add': return <EmployeeEditor key={id ?? 'new'} id={id} />
      case '/inform': return <Notifications />
      default: return <div className="panel not-found"><p>此页面不存在。</p><a href={`#${home}`} className="button primary">返回首页</a></div>
    }
  }

  return (
    <div className="admin">
      <aside className={`sidebar ${menuOpen ? 'is-open' : ''}`}>
        <a href={`#${home}`} onClick={() => setMenuOpen(false)}><Brand name="ease2k-Takeout" /></a>
        <nav id="admin-nav" aria-label="管理端导航">
          {visibleNav.map(({ label, items }) => (
            <div className="nav-group" key={label}>
              <p>{label}</p>
              {items.map(({ path: link, label: itemLabel, icon: Icon }) => (
                <a key={link} href={`#${link}`} aria-current={base === link ? 'page' : undefined} onClick={() => setMenuOpen(false)}>
                  <Icon size={19} aria-hidden="true" />{itemLabel}
                </a>
              ))}
            </div>
          ))}
        </nav>
      </aside>
      <div className="admin-main">
        <header className="topbar">
          <div className="topbar-title">
            <button className="icon-button menu-button" type="button" aria-label={menuOpen ? '关闭导航' : '打开导航'} aria-expanded={menuOpen} aria-controls="admin-nav" onClick={() => setMenuOpen(!menuOpen)}>{menuOpen ? <X size={21} /> : <Menu size={21} />}</button>
            <h1>{title}</h1>
          </div>
          <div className="topbar-tools">
            {shop.data != null && (canChangeShop
              ? <button type="button" className="store-button" onClick={() => setDialog('store')}><Status active={shop.data === 1}>{shop.data === 1 ? '营业中' : '已打烊'}</Status></button>
              : <Status active={shop.data === 1}>{shop.data === 1 ? '营业中' : '已打烊'}</Status>)}
            <button type="button" className="text-button changes-trigger" aria-label="更新日志" title="更新日志" aria-haspopup="dialog" onClick={() => setDialog('changes')}>
              <History size={17} aria-hidden="true" /><span>更新日志</span>
            </button>
            <details className="account">
              <summary aria-label="员工账号菜单"><span className="account-name">{userName}</span><span className="avatar" aria-hidden="true">{userName?.charAt(0).toUpperCase() || '员'}</span><ChevronDown size={15} aria-hidden="true" /></summary>
              <div className="account-menu">
                <button type="button" className="text-button" onClick={(event) => { event.currentTarget.closest('details')!.open = false; setDialog('password') }}><KeyRound size={16} />修改密码</button>
                <button type="button" className="text-button" onClick={signOut} disabled={logout.busy}><LogOut size={16} />{logout.busy ? '正在退出…' : '退出登录'}</button>
              </div>
            </details>
          </div>
        </header>
        <main className="main-content">{page()}</main>
      </div>
      {/* 日志随管理端构建，查看时保留当前业务页和筛选条件。 */}
      {dialog === 'changes' && (
        <Modal title="更新日志" onClose={() => setDialog(undefined)}>
          <div className="changes-feed" tabIndex={0} aria-label="管理端更新记录" role="region">
            {changes.map(({ date, items }) => (
              <section className="changes-day" key={date}>
                <h3><time dateTime={date}>{date}</time></h3>
                {items.map(({ kind, tone, text }) => (
                  <div className="changes-row" key={text}>
                    <span className={`changes-tag ${tone}`}>{kind}</span>{text}
                  </div>
                ))}
              </section>
            ))}
          </div>
        </Modal>
      )}
      {dialog === 'password' && <PasswordEditor id={session.id} onClose={() => setDialog(undefined)} onDone={signOut} />}
      {dialog === 'store' && canChangeShop && <Confirm
        title={shop.data === 1 ? '设置打烊' : '开始营业'}
        detail={shop.data === 1 ? '确认将店铺切换为打烊状态？' : '确认将店铺切换为营业状态？'}
        action={() => api(`/shop/${shop.data === 1 ? 0 : 1}`, { method: 'PUT' })}
        onClose={() => setDialog(undefined)}
        onDone={() => { setDialog(undefined); shop.reload() }}
      />}
      {canManageOrders && <OrderAlerts token={session.token} />}
    </div>
  )
}
