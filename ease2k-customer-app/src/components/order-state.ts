import { computed, signal } from '@preact/signals-react'
import { wechat } from '../api/platform'
import { changeCart, clearCustomerCart, customerSession, errorMessage, importCart, listCart, restoreGuestSession } from '../api/customer'
import type { CartItem, CartSelection } from '../api/customer'
import type { MenuItem } from './menu'

// 本机购物袋存在失效商品时，引导顾客返回菜单核对。
const localCartProductsUnavailable = '有本机商品已停售或需要重选规格，请返回菜单核对。'

export interface FlavorChoice {
  groupId: number
  value: string
}

export interface CartLine {
  key: string
  itemKey: string
  name: string
  options: FlavorChoice[]
  unitPrice: number
  quantity: number
  selection?: CartSelection
  drink?: string
  displayFlavor?: string
}

interface OrderDraft {
  id: string
  createdAt: number
  address: string
  remark: string
  lines: CartLine[]
  subtotal: number
}

interface OrderState {
  cart: CartLine[]
  drafts: OrderDraft[]
}

const storageKey = 'ease2k-Takeout:h5:order-state:v1'
const legacyStorageKey = 'ease2k-sky-out:h5:order-state:v1'

function isCartLine(value: unknown): value is CartLine {
  if (!value || typeof value !== 'object') return false
  const line = value as CartLine
  return typeof line.key === 'string'
    && typeof line.itemKey === 'string'
    && typeof line.name === 'string'
    && Number.isSafeInteger(line.unitPrice) && line.unitPrice >= 0
    && Number.isSafeInteger(line.quantity) && line.quantity > 0
    && (line.drink === undefined || typeof line.drink === 'string')
    && Array.isArray(line.options)
    && line.options.every(option => Number.isInteger(option?.groupId) && typeof option.value === 'string')
}

function isDraft(value: unknown): value is OrderDraft {
  if (!value || typeof value !== 'object') return false
  const draft = value as OrderDraft
  return typeof draft.id === 'string'
    && Number.isFinite(draft.createdAt)
    && typeof draft.address === 'string'
    && typeof draft.remark === 'string'
    && Number.isSafeInteger(draft.subtotal) && draft.subtotal >= 0
    && Array.isArray(draft.lines) && draft.lines.every(isCartLine)
}

function persistState(next: OrderState) {
  if (wechat) return
  try {
    localStorage.setItem(storageKey, JSON.stringify(next))
    localStorage.removeItem(legacyStorageKey)
  } catch {
    // The current session can still use the cart when storage is unavailable.
  }
}

function readState(): OrderState {
  if (wechat) return { cart: [], drafts: [] }
  try {
    const stored = localStorage.getItem(storageKey)
    const legacy = stored === null ? localStorage.getItem(legacyStorageKey) : null
    const value = (JSON.parse(stored ?? legacy ?? '{}') ?? {}) as Partial<OrderState>
    const savedState: OrderState = {
      cart: Array.isArray(value.cart) ? value.cart.filter(isCartLine) : [],
      drafts: Array.isArray(value.drafts) ? value.drafts.filter(isDraft) : [],
    }
    if (legacy !== null) persistState(savedState)
    return savedState
  } catch {
    return { cart: [], drafts: [] }
  }
}

const state = signal(readState())
const serverCart = signal<CartLine[]>([])
// 刷新期间禁止写入，连续加减则按点击顺序排队，队列清空后才允许结算。
export const refreshingCart = signal(false)
const pending = signal(0)
export const cartBusy = computed(() => refreshingCart.value || pending.value > 0)
let queue = Promise.resolve(true)
let sessionVersion = 0
export const cartError = signal('')
export const cartReady = signal(false)
export const guestCart = computed(() => state.value.cart)
export const cart = computed(() => customerSession.value ? serverCart.value : guestCart.value)
export const drafts = computed(() => state.value.drafts)
export const cartCount = computed(() => cart.value.reduce((count, line) => count + line.quantity, 0))
export const cartSubtotal = computed(() => cart.value.reduce((total, line) => total + line.unitPrice * line.quantity, 0))

// 只在身份变化时清理状态，同用户刷新令牌不影响排队操作。
let lastCustomer = customerSession.value?.id
customerSession.subscribe(current => {
  const previous = lastCustomer
  if (current?.id === previous) return
  lastCustomer = current?.id
  // 首次建立访客或微信会话时保留排队操作，退出或换人时作废。
  if (previous != null || current?.kind === 'paired') sessionVersion++
  serverCart.value = []
  cartReady.value = false
  cartError.value = ''
})

function updateCart(nextCart: CartLine[]) {
  const next = { ...state.value, cart: nextCart }
  state.value = next
  persistState(next)
}

export async function addItem(item: MenuItem, options: FlavorChoice[] = [], drinks: string[] = []) {
  const ordered = [...drinks].sort((a, b) => item.drinks.findIndex(option => option.name === a) - item.drinks.findIndex(option => option.name === b))
  const drink = ordered.length ? ordered.join('、') : undefined
  if (drinkCost(item, drink) === null) return false
  return mutateCart(() => changeCart(selectionFor(item.key, options, drink), 1))
}

export function adjustQuantity(key: string, change: -1 | 1): Promise<boolean> {
  if (customerSession.value) {
    const selection = serverCart.value.find(line => line.key === key)?.selection
    return selection ? mutateCart(() => changeCart(selection, change)) : Promise.resolve(false)
  }
  updateCart(guestCart.value
    .map(line => line.key === key ? { ...line, quantity: line.quantity + change } : line)
    .filter(line => line.quantity > 0))
  return Promise.resolve(true)
}

export function refreshCart(items: MenuItem[]) {
  if (!guestCart.value.length) return
  const current = new Map(items.map(item => [item.key, item]))
  const reconciled = guestCart.value.flatMap(line => {
    const item = current.get(line.itemKey)
    if (!item || item.flavors.length !== line.options.length) return []
    if (!item.flavors.every(group => line.options.some(option => option.groupId === group.id && group.options.includes(option.value)))) return []
    const drink = line.drink || (item.drinkCount ? Array(item.drinkCount).fill(item.drinks[0].name).join('、') : undefined)
    const extra = drinkCost(item, drink)
    if (extra === null) return []
    const key = drink ? JSON.stringify([item.key, line.options, drink]) : JSON.stringify([item.key, line.options])
    return [{ ...line, key, drink, name: item.name, unitPrice: item.unitPrice + extra }]
  })
  const lines = new Map<string, CartLine>()
  for (const line of reconciled) {
    const existing = lines.get(line.key)
    lines.set(line.key, { ...line, quantity: line.quantity + (existing?.quantity ?? 0) })
  }
  updateCart([...lines.values()])
}

function drinkCost(item: MenuItem, selection?: string) {
  const drinks = selection ? selection.split('、') : []
  if (drinks.length !== item.drinkCount) return null
  let extra = 0
  for (const name of drinks) {
    const choice = item.drinks.find(drink => drink.name === name)
    if (!choice || !Number.isFinite(choice.extraCents)) return null
    extra += choice.extraCents
  }
  return extra
}

function selectionFor(itemKey: string, options: FlavorChoice[], drink?: string): CartSelection {
  const id = Number(itemKey.slice(itemKey.indexOf('-') + 1))
  return itemKey.startsWith('setmeal-')
    ? { setmealId: id, dishFlavor: drink || null }
    : { dishId: id, dishFlavor: options.map(option => option.value).join(',') || null }
}

function serverLine(item: CartItem): CartLine {
  const selection = item.setmealId
    ? { setmealId: item.setmealId, dishFlavor: item.dishFlavor || null }
    : { dishId: item.dishId, dishFlavor: item.dishFlavor || null }
  return {
    key: String(item.id),
    itemKey: item.setmealId ? `setmeal-${item.setmealId}` : `dish-${item.dishId}`,
    name: item.name,
    quantity: item.number,
    unitPrice: Math.round(Number(item.amount) * 100),
    displayFlavor: item.dishFlavor || undefined,
    options: [],
    selection,
  }
}

async function fetchCart() {
  serverCart.value = (await listCart()).map(serverLine)
  cartReady.value = true
}

export async function reloadCart(onlyRestore = false) {
  if (cartBusy.value) return false
  refreshingCart.value = true
  cartError.value = ''
  try {
    if (onlyRestore && !await restoreGuestSession()) return false
    await fetchCart()
    return true
  } catch (error) {
    cartReady.value = false
    cartError.value = errorMessage(error)
    return false
  } finally {
    refreshingCart.value = false
  }
}

function mutateCart(update: () => Promise<CartItem[]>) {
  if (refreshingCart.value) return Promise.resolve(false)
  const version = sessionVersion
  if (!pending.value) {
    queue = Promise.resolve(true)
    cartError.value = ''
  }
  pending.value++
  queue = queue.then(async success => {
    // 前一次写入失败时保留错误，避免继续基于不确定的数量操作。
    if (!success || version !== sessionVersion) return false
    try {
      const items = await update()
      if (version !== sessionVersion) return false
      serverCart.value = items.map(serverLine)
      cartReady.value = true
      return true
    } catch (error) {
      if (version === sessionVersion) {
        cartReady.value = false
        cartError.value = errorMessage(error)
      }
      return false
    }
  }).finally(() => { pending.value-- })
  return queue
}

export const clearCart = () => mutateCart(clearCustomerCart)

export async function importGuestCart(items: MenuItem[]) {
  if (!customerSession.value || cartBusy.value || !guestCart.value.length) return false
  const menu = new Map(items.map(item => [item.key, item]))
  // 先核对本机保存的口味组 ID，整批提交成功后才清除本机条目。
  const lines = guestCart.value
  const imported = await mutateCart(async () => {
    const selections = lines.map(line => {
      const item = menu.get(line.itemKey)
      if (!item || drinkCost(item, line.drink) === null
        || item.flavors.length !== line.options.length
        || !item.flavors.every(group => line.options.some(option => option.groupId === group.id && group.options.includes(option.value)))) {
        throw new Error(localCartProductsUnavailable)
      }
      return { ...selectionFor(line.itemKey, line.options, line.drink), quantity: line.quantity }
    })
    return importCart(selections)
  })
  if (imported && lines === guestCart.value) updateCart([])
  return imported
}
