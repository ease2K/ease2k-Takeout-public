import { useEffect, useState, useSyncExternalStore } from 'react'
import type { FormEvent } from 'react'
import { ArrowRight, Bell, Boxes, ChevronDown, ClipboardList, CookingPot, Eye, EyeOff, House, KeyRound, LogOut, Menu, Package, TrendingUp, Users, X } from 'lucide-react'
import { api, readSession, saveSession } from './api'
import type { Id, Session } from './api'
import { Confirm, ErrorNotice, Field, Status, useOperation, useResource } from './ui'
import Dashboard from './pages/Dashboard'
import { Employees, EmployeeEditor, PasswordEditor } from './pages/Employees'
import Categories from './pages/Categories'
import { Catalog, ProductEditor } from './pages/Catalog'
import { Orders } from './pages/Orders'
import Reports from './pages/Reports'
import Notifications from './pages/Notifications'
import newOrderSound from './assets/new-order.mp3'
import orderReminderSound from './assets/order-reminder.mp3'

const navGroups = [
  {
    label: '营业',
    items: [
      { path: '/dashboard', label: '工作台', icon: House },
      { path: '/order', label: '订单管理', icon: ClipboardList },
    ],
  },
  {
    label: '菜单',
    items: [
      { path: '/category', label: '分类管理', icon: Boxes },
      { path: '/dish', label: '菜品管理', icon: CookingPot },
      { path: '/setmeal', label: '套餐管理', icon: Package },
    ],
  },
  {
    label: '管理',
    items: [
      { path: '/statistics', label: '数据统计', icon: TrendingUp },
      { path: '/employee', label: '员工管理', icon: Users },
      { path: '/inform', label: '通知中心', icon: Bell },
    ],
  },
]
const nav = navGroups.flatMap(({ items }) => items)
const loadStore = (signal: AbortSignal) => api<number>('/shop/status', { signal })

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

function allowedRedirect(path?: string | null) {
  const route = path?.split('?')[0]
  return route && (nav.some((item) => item.path === route) || ['/employee/add', '/dish/add', '/setmeal/add'].includes(route))
    ? path!
    : '/dashboard'
}

export default function App() {
  const [session, setSession] = useState(readSession)
  const [expired, setExpired] = useState(false)
  const location = useSyncExternalStore(subscribeLocation, locationPath)
  const [path, search] = location.split('?')
  const params = new URLSearchParams(search)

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
      const redirect = allowedRedirect(location)
      replaceRoute(`/login?redirect=${encodeURIComponent(redirect)}`)
    } else if (session && (path === '/' || path === '/login')) {
      replaceRoute(allowedRedirect(new URLSearchParams(search).get('redirect')))
    }
  }, [session, location, path, search])

  function login(value: Session) {
    saveSession(value)
    setExpired(false)
    setSession(value)
    replaceRoute(allowedRedirect(params.get('redirect')))
  }

  function logout() {
    saveSession(null)
    setExpired(false)
    setSession(null)
    replaceRoute('/login')
  }

  if (!session) return <Login onLogin={login} expired={expired} />
  const route = path === '/' || path === '/login' ? '/dashboard' : path
  return <Admin session={session} path={route} search={search ?? ''} onLogout={logout} />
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
      if (!username) throw new Error('请输入员工账号。')
      const session = await api<Session>('/employee/login', { method: 'POST', body: { username, password } })
      if (!session?.token) throw new Error('登录接口未返回有效凭证。')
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

function Admin({ session, path, search, onLogout }: { session: Session; path: string; search: string; onLogout: () => void }) {
  const [menuOpen, setMenuOpen] = useState(false)
  const [dialog, setDialog] = useState<'password' | 'store'>()
  const logout = useOperation()
  const shop = useResource(loadStore)
  const socket = useOrderSocket(session.token)
  const userName = session.name || session.userName
  const params = new URLSearchParams(search)
  const id = params.get('id') ?? undefined
  const base = '/' + path.split('/')[1]
  const title = path.endsWith('/add') && ['/employee', '/dish', '/setmeal'].includes(base)
    ? `${id ? '编辑' : '新增'}${{ '/employee': '员工', '/dish': '菜品', '/setmeal': '套餐' }[base]}`
    : nav.find((item) => item.path === path)?.label ?? '页面未找到'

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
    switch (path) {
      case '/dashboard': return <Dashboard name={userName} />
      case '/order': return <Orders key={search} initialStatus={params.get('status') ?? ''} initialOrderId={params.get('orderId') ?? undefined} />
      case '/category': return <Categories />
      case '/dish': return <Catalog key="dish" kind="dish" />
      case '/setmeal': return <Catalog key="setmeal" kind="setmeal" />
      case '/dish/add': return <ProductEditor key={`dish:${id ?? ''}`} kind="dish" id={id} />
      case '/setmeal/add': return <ProductEditor key={`setmeal:${id ?? ''}`} kind="setmeal" id={id} />
      case '/statistics': return <Reports />
      case '/employee': return <Employees currentUsername={session.userName} />
      case '/employee/add': return <EmployeeEditor key={id ?? 'new'} id={id} />
      case '/inform': return <Notifications />
      default: return <div className="panel not-found"><p>此页面不存在。</p><a href="#/dashboard" className="button primary">返回工作台</a></div>
    }
  }

  return (
    <div className="admin">
      <aside className={`sidebar ${menuOpen ? 'is-open' : ''}`}>
        <a href="#/dashboard" onClick={() => setMenuOpen(false)}><Brand name="ease2k-Takeout" /></a>
        <nav id="admin-nav" aria-label="管理端导航">
          {navGroups.map(({ label, items }) => (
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
            {shop.data != null && <button type="button" className="store-button" onClick={() => setDialog('store')}><Status active={shop.data === 1}>{shop.data === 1 ? '营业中' : '已打烊'}</Status></button>}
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
      {dialog === 'password' && <PasswordEditor id={session.id} onClose={() => setDialog(undefined)} onDone={signOut} />}
      {dialog === 'store' && <Confirm
        title={shop.data === 1 ? '设置打烊' : '开始营业'}
        detail={shop.data === 1 ? '确认将店铺切换为打烊状态？' : '确认将店铺切换为营业状态？'}
        action={() => api(`/shop/${shop.data === 1 ? 0 : 1}`, { method: 'PUT' })}
        onClose={() => setDialog(undefined)}
        onDone={() => { setDialog(undefined); shop.reload() }}
      />}
      {socket.notice && <aside className="live-notice" role="status">
        <div className="section-heading"><strong>{socket.notice.type === 1 ? '有新订单' : '客户催单'}</strong><button className="icon-button" type="button" aria-label="关闭通知" onClick={socket.dismiss}><X size={17} /></button></div>
        <p>{socket.notice.content}</p>
        <a href={socket.notice.orderId ? `#/order?orderId=${encodeURIComponent(socket.notice.orderId)}` : '#/order?status=2'} onClick={socket.dismiss}>查看订单</a>
      </aside>}
    </div>
  )
}
