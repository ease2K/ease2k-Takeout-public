import { useEffect, useState } from 'react'
import { View } from '@tarojs/components'
import { getSetmealContents } from '../api/customer'

// 关闭弹层或切换套餐后，忽略先前的异步结果。
export default function SetmealContents({ id }: { id: number }) {
  const [summary, setSummary] = useState('正在读取套餐明细…')
  useEffect(() => {
    let active = true
    getSetmealContents(id)
      .then((items) => {
        if (active) setSummary(items.map((item) => item.name + ' × ' + item.copies).join('、'))
      })
      .catch(() => {
        if (active) setSummary('暂时无法读取套餐明细，请稍后重试。')
      })
    return () => {
      active = false
    }
  }, [id])
  return summary ? <View className="detail-desc">{summary}</View> : null
}
