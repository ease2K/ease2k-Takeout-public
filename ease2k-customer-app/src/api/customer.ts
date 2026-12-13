import { readonly, shallowRef } from 'vue'

interface IssuedSession { id: number; token: string }
interface CustomerSession extends IssuedSession { kind: 'guest' | 'paired' }
interface GuestSessionResponse extends IssuedSession { created: boolean }
interface ApiResult<T> { code: number; msg?: string; data: T }
interface PairChallenge { code: string; proof: string; expiresIn: number }
type Method = 'GET' | 'POST' | 'PUT' | 'DELETE'

const sessionKey = 'ease2k-Takeout:h5:session:v1'
const legacySessionKey = 'ease2k-sky-out:h5:session:v1'

function storePairedSession(value: CustomerSession | null) {
  try {
    if (value?.kind === 'paired') sessionStorage.setItem(sessionKey, JSON.stringify(value))
    else sessionStorage.removeItem(sessionKey)
    sessionStorage.removeItem(legacySessionKey)
  } catch {
    // The current page can still use the in-memory session.
  }
}

function storedSession(): CustomerSession | null {
  try {
    const stored = sessionStorage.getItem(sessionKey)
    const legacy = stored === null ? sessionStorage.getItem(legacySessionKey) : null
    const value = JSON.parse(stored ?? legacy ?? 'null') as (IssuedSession & { kind?: string }) | null
    if (!value || value.kind === 'guest' || !Number.isSafeInteger(value.id) || typeof value.token !== 'string') return null

    const pairedSession: CustomerSession = { ...value, kind: 'paired' }
    if (legacy !== null) storePairedSession(pairedSession)
    return pairedSession
  } catch {
    return null
  }
}

const session = shallowRef(storedSession())
export const customerSession = readonly(session)

export function setCustomerSession(value: CustomerSession | null) {
  session.value = value
  storePairedSession(value)
}

export class CustomerApiError extends Error {}

class SessionExpired extends Error {
  constructor() { super('访客会话已失效，请刷新页面后重试。') }
}

function sameCustomer(expected: CustomerSession | null, candidate = session.value) {
  return expected?.id === candidate?.id && expected?.kind === candidate?.kind
}

async function send<T>(path: string, method: Method, body?: object, current?: CustomerSession): Promise<T> {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), 15_000)
  let response: Response
  try {
    response = await fetch(path, {
      method,
      headers: {
        Accept: 'application/json',
        ...(body ? { 'Content-Type': 'application/json' } : {}),
        ...(current ? { authentication: current.token } : {}),
      },
      cache: 'no-store',
      credentials: 'same-origin',
      body: body ? JSON.stringify(body) : undefined,
      signal: controller.signal,
    })
  } catch {
    throw new Error('无法连接服务，请检查网络后重试。')
  } finally {
    clearTimeout(timer)
  }
  if (current && !sameCustomer(current)) throw new CustomerApiError('当前顾客已切换，请刷新页面后重试。')
  if (current && response.status === 401) throw new SessionExpired()
  const result = await response.json().catch(() => null) as ApiResult<T> | null
  if (current && !sameCustomer(current)) throw new CustomerApiError('当前顾客已切换，请刷新页面后重试。')
  if (response.ok && result?.code === 1) return result.data
  if (response.ok && result?.code === 0) throw new CustomerApiError(result.msg || '操作失败，请重试。')
  throw new Error('顾客服务暂时不可用，请稍后重试。')
}

export async function logoutPairedSession() {
  const current = session.value
  if (current?.kind !== 'paired') return
  try {
    await send<void>('/user/user/logout', 'POST', undefined, current)
  } catch {
    // 即使令牌已过期或网络失败，也可以结束本地的关联会话。
  } finally {
    if (session.value === current) setCustomerSession(null)
  }
}

let guestLookup: Promise<CustomerSession | null> | undefined

function lookupGuest(create: boolean) {
  if (guestLookup) return guestLookup

  const startSession = session.value
  const exchange = (allowCreate: boolean) =>
    send<GuestSessionResponse | null>('/user/user/h5/guest', 'POST', { create: allowCreate })
  const lookup = async (): Promise<CustomerSession | null> => {
    if (!sameCustomer(startSession)) return session.value
    const result = await exchange(create)
    if (!sameCustomer(startSession)) return session.value
    if (!result) return null
    if (result.created) {
      const restored = await exchange(false)
      if (!sameCustomer(startSession)) return session.value
      if (restored?.id !== result.id) throw new Error('请允许本站保存 Cookie，再使用地址簿或下单。')
      return { id: restored.id, token: restored.token, kind: 'guest' }
    }
    return { id: result.id, token: result.token, kind: 'guest' }
  }

  const locks = globalThis.navigator?.locks
  guestLookup = (locks ? locks.request('ease2k-h5-guest', lookup) : lookup())
    .then(found => {
      if (!sameCustomer(startSession)) return session.value
      if (found) setCustomerSession(found)
      return found
    })
    .finally(() => { guestLookup = undefined })
  return guestLookup
}

export function restoreGuestSession() {
  return session.value ? Promise.resolve(session.value) : lookupGuest(false)
}

async function requireCustomerSession() {
  if (session.value) return session.value
  // A pending restore from the menu may finish without finding an existing visitor.
  const found = await lookupGuest(true) ?? await lookupGuest(true)
  if (!found) throw new Error('暂时无法建立访客会话，请重试。')
  return found
}

async function request<T>(path: string, method: Method = 'GET', body?: object): Promise<T> {
  const current = await requireCustomerSession()
  try {
    return await send<T>(path, method, body, current)
  } catch (reason) {
    if (!(reason instanceof SessionExpired)) throw reason
    if (!sameCustomer(current)) throw new CustomerApiError('当前顾客已切换，请刷新页面后重试。')
    if (current.kind === 'paired') {
      setCustomerSession(null)
      throw new CustomerApiError('小程序关联已过期。可重新同步小程序，或以访客继续。')
    }
    const renewed = session.value?.token !== current.token ? session.value : await lookupGuest(false)
    if (!sameCustomer(current, renewed)) {
      if (!renewed && sameCustomer(current)) setCustomerSession(null)
      throw new CustomerApiError('当前访客会话已变化，请刷新页面后再操作。')
    }
    if (!renewed) throw reason
    return send<T>(path, method, body, renewed)
  }
}

export const startPairing = () => send<PairChallenge>('/user/user/h5/start', 'POST')
export async function redeemPairing(code: string, proof: string): Promise<CustomerSession | null> {
  const linked = await send<IssuedSession | null>('/user/user/h5/redeem', 'POST', { code, proof })
  return linked ? { ...linked, kind: 'paired' } : null
}

export interface AddressInput {
  consignee: string
  sex: string
  phone: string
  provinceCode: string
  provinceName: string
  cityCode: string
  cityName: string
  districtCode: string
  districtName: string
  detail: string
  label: string
}

export interface Address extends AddressInput { id: number; isDefault: number }

const addressPath = '/user/addressBook'
export const listAddresses = () => request<Address[]>(`${addressPath}/list`)
export const getAddress = (id: number) => request<Address>(`${addressPath}/${id}`)
export const saveAddress = (address: AddressInput, id?: number) => id === undefined
  ? request<void>(addressPath, 'POST', address)
  : request<void>(addressPath, 'PUT', { ...address, id })
export const removeAddress = (id: number) => request<void>(`${addressPath}?id=${id}`, 'DELETE')
export const setDefaultAddress = (id: number) => request<void>(`${addressPath}/default`, 'PUT', { id })

export function addressText(address: AddressInput) {
  const city = ['市辖区', '县', address.provinceName].includes(address.cityName) ? '' : address.cityName
  return [address.provinceName, city, address.districtName, address.detail].filter(Boolean).join('')
}

export const addressLabels: Record<string, string> = { '1': '公司', '2': '家', '3': '学校' }

export interface CartSelection { dishId?: number; setmealId?: number; dishFlavor?: string | null }
export interface CartItem extends CartSelection {
  id: number
  name: string
  amount: number | string
  number: number
}

const cartPath = '/user/shoppingCart'
export const listCart = () => request<CartItem[]>(`${cartPath}/list`)
// 写操作直接返回最新购物袋，批量导入只提交规格及目标数量。
export const importCart = (items: (CartSelection & { quantity: number })[]) =>
  request<CartItem[]>(`${cartPath}/batch`, 'POST', items)
export const changeCart = (item: CartSelection, change: -1 | 1) =>
  request<CartItem[]>(`${cartPath}/${change === 1 ? 'add' : 'sub'}`, 'POST', item)
export const clearCustomerCart = () => request<CartItem[]>(`${cartPath}/clean`, 'DELETE')

export interface OrderInput {
  addressBookId: number
  remark: string
  estimatedDeliveryTime: string
  deliveryStatus: number
  tablewareStatus: number
  tablewareNumber: number
  packAmount: number
  amount: number
}

export interface SubmittedOrder { id: number; orderNumber: string; orderAmount: number | string }
interface OrderItem { id: number; name: string; dishFlavor?: string; amount: number | string; number: number }
export interface CustomerOrder {
  id: number
  number: string
  orderTime: string
  status: number
  payStatus: number
  amount: number | string
  address: string
  consignee?: string
  phone?: string
  remark?: string
  estimatedDeliveryTime?: string
  deliveryStatus?: number
  packAmount: number
  tablewareStatus?: number
  tablewareNumber?: number
  orderDishes?: string
  orderDetailList?: OrderItem[]
}

const orderPath = '/user/order'
export const submitOrder = (input: OrderInput) => request<SubmittedOrder>(`${orderPath}/submit`, 'POST', input)
export const getOrder = (id: number) => request<CustomerOrder>(`${orderPath}/orderDetail/${id}`)
export const listOrders = (page: number, status?: number) => request<{ records: CustomerOrder[]; total: number }>(
  `${orderPath}/historyOrders?page=${page}&pageSize=10${status === undefined ? '' : `&status=${status}`}`,
)
export const payOrder = (orderNumber: string) => request<void>(`${orderPath}/payment`, 'PUT', { orderNumber })
export const cancelOrder = (id: number) => request<void>(`${orderPath}/cancel/${id}`, 'PUT')
export const repeatOrder = (id: number) => request<void>(`${orderPath}/repetition/${id}`, 'POST')
export const remindOrder = (id: number) => request<void>(`${orderPath}/reminder/${id}`)

export const orderStatuses: Record<number, string> = { 1: '待付款', 2: '待接单', 3: '已接单', 4: '派送中', 5: '已完成', 6: '已取消' }

export function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : '操作失败，请稍后重试。'
}

export function openMiniProgramLink() {
  uni.navigateTo({ url: '/pages/login/index' })
}
