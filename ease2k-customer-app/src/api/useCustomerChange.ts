import { useEffect } from 'react'
import { customerSession } from './customer'

// 只在账号变化时清空页面数据，卸载时取消订阅。
export function useCustomerChange(reset: (current?: number, previous?: number) => void) {
  useEffect(() => {
    let previous = customerSession.value?.id
    return customerSession.subscribe(current => {
      if (current?.id !== previous) reset(current?.id, previous)
      previous = current?.id
    })
  }, [reset])
}
