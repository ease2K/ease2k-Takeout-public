import { useDidShow } from '@tarojs/taro'
import CustomerMenu from '../../components/CustomerMenu'
import { reloadCart } from '../../components/order-state'

// 从地址簿、订单或配对页返回时按当前会话刷新购物袋。
export default function MenuPage() {
  useDidShow(() => {
    void reloadCart(true)
  })
  return <CustomerMenu />
}
