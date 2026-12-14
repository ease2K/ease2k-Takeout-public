import { signal } from '@preact/signals-react'
import Taro from '@tarojs/taro'
import { customerSession } from '../api/customer'

export const checkoutAddressId = signal<number | null>(null)
// 切换用户时丢弃上一个账号的地址选择。
let lastCustomer = customerSession.value?.id
customerSession.subscribe(current => {
  if (current?.id !== lastCustomer) checkoutAddressId.value = null
  lastCustomer = current?.id
})

// 门店按北京时间营业，避免依赖微信运行环境的 Intl 时区数据。
export function businessDateTime(time = Date.now()) {
  return new Date(time + 8 * 3600000).toISOString().slice(0, 19).replace('T', ' ')
}

export function deliverySlots(time: number) {
  const now = businessDateTime(time)
  const today = now.slice(0, 10)
  const tomorrow = businessDateTime(time + 86_400_000).slice(0, 10)
  return [today, tomorrow].flatMap((date, day) => Array.from({ length: 29 }, (_, index) => {
    const hour = String(9 + Math.floor(index / 2)).padStart(2, '0')
    const timeOfDay = `${hour}:${index % 2 === 0 ? '00' : '30'}`
    return { value: `${date} ${timeOfDay}:00`, label: `${day === 0 ? '今天' : '明天'} ${timeOfDay}` }
  })).filter(slot => slot.value > now)
}

export function paymentTimeLeft(orderTime: string, now = Date.now()) {
  const stamped = orderTime.replace(' ', 'T')
  const timestamp = Date.parse(/(?:Z|[+-]\d\d:\d\d)$/.test(stamped) ? stamped : `${stamped}+08:00`)
  return Number.isFinite(timestamp) ? Math.max(0, Math.ceil((timestamp + 900_000 - now) / 1000)) : null
}

export function goBack(fallback = '/pages/index/index') {
  if (Taro.getCurrentPages().length > 1) Taro.navigateBack()
  else Taro.reLaunch({ url: fallback })
}
