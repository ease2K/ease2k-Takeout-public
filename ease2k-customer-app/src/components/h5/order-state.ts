import { computed, ref, watch } from 'vue'
import { changeCart, clearCustomerCart, customerSession, errorMessage, listCart, restoreGuestSession } from '../../api/customer'
import type { CartItem, CartSelection } from '../../api/customer'
import type { MenuItem } from './menu'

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
  try {
    localStorage.setItem(storageKey, JSON.stringify(next))
    localStorage.removeItem(legacyStorageKey)
  } catch {
    // The current session can still use the cart when storage is unavailable.
  }
}

function readState(): OrderState {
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

const state = ref(readState())
const serverCart = ref<CartLine[]>([])
export const cartBusy = ref(false)
export const cartError = ref('')
export const cartReady = ref(false)
export const guestCart = computed(() => state.value.cart)
export const cart = computed(() => customerSession.value ? serverCart.value : guestCart.value)
export const drafts = computed(() => state.value.drafts)
export const cartCount = computed(() => cart.value.reduce((count, line) => count + line.quantity, 0))
export const cartSubtotal = computed(() => cart.value.reduce((total, line) => total + line.unitPrice * line.quantity, 0))

watch(() => customerSession.value?.id, () => {
  serverCart.value = []
  cartReady.value = false
  cartError.value = ''
}, { flush: 'sync' })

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
  cartBusy.value = true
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
    cartBusy.value = false
  }
}

async function mutateCart(update: () => Promise<void>) {
  if (cartBusy.value) return false
  cartBusy.value = true
  cartError.value = ''
  try {
    await update()
    await fetchCart()
    return true
  } catch (error) {
    cartReady.value = false
    cartError.value = errorMessage(error)
    return false
  } finally {
    cartBusy.value = false
  }
}

export const clearCart = () => mutateCart(clearCustomerCart)

export async function importGuestCart(items: MenuItem[]) {
  if (!customerSession.value || cartBusy.value || !guestCart.value.length) return false
  const menu = new Map(items.map(item => [item.key, item]))
  return mutateCart(async () => {
    const existing = await listCart()
    for (const line of [...guestCart.value]) {
      const item = menu.get(line.itemKey)
      if (!item || drinkCost(item, line.drink) === null
        || item.flavors.length !== line.options.length
        || !item.flavors.every(group => line.options.some(option => option.groupId === group.id && group.options.includes(option.value)))) {
        throw new Error('有本机商品已停售或需要重选规格，请返回菜单核对。')
      }
      const selection = selectionFor(line.itemKey, line.options, line.drink)
      const quantity = existing.filter(row => (row.dishId || undefined) === selection.dishId
        && (row.setmealId || undefined) === selection.setmealId
        && (row.dishFlavor || null) === selection.dishFlavor).reduce((sum, row) => sum + Number(row.number), 0)
      for (let added = quantity; added < line.quantity; added++) await changeCart(selection, 1)
      updateCart(guestCart.value.filter(item => item.key !== line.key))
    }
  })
}
