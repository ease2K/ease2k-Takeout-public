import { ref, watch } from 'vue'
import { customerSession } from '../../api/customer'

export const checkoutAddressId = ref<number | null>(null)
watch(() => customerSession.value?.id, () => { checkoutAddressId.value = null }, { flush: 'sync' })

const businessClock = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
})

export function businessDateTime(time = Date.now()) {
  const parts = Object.fromEntries(businessClock.formatToParts(time).map(part => [part.type, part.value]))
  return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}:${parts.second}`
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
  if (getCurrentPages().length > 1) uni.navigateBack()
  else uni.reLaunch({ url: fallback })
}
