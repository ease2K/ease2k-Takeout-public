import Taro from '@tarojs/taro'
import { endpoint } from '../api/platform'

// 两端按同一接口读取菜品、套餐和分类。
// 接口响应无法转换为菜单或营业状态时使用本地提示。
const menuApiResponseInvalid = '顾客端接口响应异常'
const menuCategoryResponseInvalid = '分类响应格式异常'
const menuProductsResponseInvalid = '菜单响应格式异常'
const menuShopStatusInvalid = '营业状态响应异常'

export interface Category {
  id: number
  name: string
  type: 1 | 2
}

interface DishFlavor {
  id: number
  name: string
  value: string
}

interface MenuResponseItem {
  id: number
  name: string
  categoryId: number
  image?: string
  description?: string
  price: number | string
  status: number
  salesLast30Days?: number
  flavors?: DishFlavor[]
  drinkOptions?: { name: string; extraPrice: number | string }[]
  drinkCount?: number
}

export interface FlavorGroup {
  id: number
  name: string
  options: string[]
}

export interface MenuItem {
  key: string
  id: number
  kind: 'dish' | 'setmeal'
  categoryId: number
  name: string
  image?: string
  description?: string
  unitPrice: number
  salesLast30Days: number
  flavors: FlavorGroup[]
  drinks: { name: string; extraCents: number }[]
  drinkCount: number
}

interface Result<T> {
  code: number
  data: T
}

function get<T>(path: string): Promise<T> {
  return new Promise((resolve, reject) => {
    Taro.request({
      url: endpoint(path),
      timeout: 10000,
      success(response) {
        const result = response.data as Result<T> | null
        if (response.statusCode === 200 && result?.code === 1 && result.data != null) {
          resolve(result.data)
        } else {
          reject(new Error(menuApiResponseInvalid))
        }
      },
      fail: reject,
    })
  })
}

function parseFlavor(group: DishFlavor): FlavorGroup[] {
  try {
    const options: unknown = JSON.parse(group.value)
    if (Array.isArray(options)) {
      const valid = options.filter((option): option is string => typeof option === 'string' && option.trim().length > 0)
      if (valid.length) return [{ id: group.id, name: group.name, options: [...new Set(valid)] }]
    }
  } catch {
    // Legacy rows with malformed flavor data can still be listed.
  }
  return []
}

export async function fetchMenu() {
  // 一次拉取整份菜单，按分类分桶后沿用服务端分类顺序。
  const { categories: categoryData, dishes, setmeals } = await get<{
    categories: Category[]; dishes: MenuResponseItem[]; setmeals: MenuResponseItem[]
  }>('/user/menu')
  if (!Array.isArray(categoryData)) throw new Error(menuCategoryResponseInvalid)
  if (!Array.isArray(dishes) || !Array.isArray(setmeals)) throw new Error(menuProductsResponseInvalid)
  const categories = categoryData.filter(category => category.type === 1 || category.type === 2)
  const groups = new Map<number, MenuResponseItem[]>()
  for (const item of [...dishes, ...setmeals]) {
    const group = groups.get(item.categoryId)
    if (group) group.push(item)
    else groups.set(item.categoryId, [item])
  }
  const items = categories.flatMap(category => {
    const kind = category.type === 2 ? 'setmeal' : 'dish'
    const data = groups.get(category.id) ?? []
    return data.flatMap((item): MenuItem[] => {
      if (item.status !== 1 || item.price == null || item.price === '') return []
      const amount = Number(item.price)
      if (!Number.isFinite(amount) || amount < 0) return []
      return [{
        key: `${kind}-${item.id}`,
        id: item.id,
        kind,
        categoryId: category.id,
        name: item.name,
        image: item.image,
        description: item.description,
        unitPrice: Math.round(amount * 100),
        salesLast30Days: item.salesLast30Days ?? 0,
        flavors: (item.flavors ?? []).flatMap(parseFlavor),
        drinks: (item.drinkOptions ?? []).map(drink => ({ name: drink.name, extraCents: Math.round(Number(drink.extraPrice) * 100) })),
        drinkCount: item.drinkOptions?.length ? (item.drinkCount || 1) : 0,
      }]
    })
  })

  return { categories, items }
}

export async function fetchShopStatus() {
  const status = await get<number>('/user/shop/status')
  if (status !== 0 && status !== 1) throw new Error(menuShopStatusInvalid)
  return status === 1
}

export const shopStatusError = '暂时无法确认营业状态，请稍后重试。'

export function showShopClosed() {
  Taro.showModal({ title: '本店已打烊', content: '请在营业后再下单。', showCancel: false })
}

export function formatPrice(cents: number) {
  return (cents / 100).toFixed(2)
}
