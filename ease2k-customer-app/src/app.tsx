import type { PropsWithChildren } from 'react'
import './styles/customer.css'

// 页面由 Taro 按路由挂载，共享购物袋与当前会话。
export default function App({ children }: PropsWithChildren) {
  return children
}
