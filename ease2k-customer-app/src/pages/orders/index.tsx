import Taro, { useDidShow } from '@tarojs/taro'
import { View, Button, Text } from '@tarojs/components'
import { useSignals } from '@preact/signals-react/runtime'
import { useSignal } from '@preact/signals-react'
import { useRef } from 'react'
import { errorMessage, listOrders, orderStatuses } from '../../api/customer'
import type { CustomerOrder } from '../../api/customer'
import CartLines from '../../components/CartLines'
import { goBack } from '../../components/checkout-data'
import { formatPrice } from '../../components/menu'
import { drafts } from '../../components/order-state'
import Choice from '../../components/Choice'
import { useCustomerChange } from '../../api/useCustomerChange'

// 切换筛选条件时丢弃上一次请求的分页结果。
export default function OrdersPage() {
  useSignals()

  const orders = useSignal<CustomerOrder[]>([])
  const filter = useSignal<number>()
  const page = useSignal(0)
  const total = useSignal(0)
  const loading = useSignal(false)
  const error = useSignal('')
  const dateFormat = { format: (time: number) => new Date(time).toLocaleString() }
  const revision = useRef(0)

  useDidShow(() => {
    void load(true)
  })
  useCustomerChange((current, previous) => {
    if (previous === undefined || current === previous) return
    orders.value = []
    page.value = 0
    total.value = 0
  })

  async function load(reset: boolean) {
    if (!reset && loading.value) return
    const current = ++revision.current
    if (reset) {
      orders.value = []
      page.value = 0
      total.value = 0
    }
    const nextPage = page.value + 1
    loading.value = true
    error.value = ''
    try {
      const result = await listOrders(nextPage, filter.value)
      if (current !== revision.current) return
      orders.value = [...orders.value, ...result.records]
      page.value = nextPage
      total.value = result.total
    } catch (reason) {
      if (current === revision.current) error.value = errorMessage(reason)
    } finally {
      if (current === revision.current) loading.value = false
    }
  }

  function filterOrders(value: string) {
    filter.value = value ? Number(value) : undefined
    void load(true)
  }

  function showOrder(id: number) {
    Taro.navigateTo({ url: '/pages/orders/detail?id=' + id })
  }

  return (
    <View className="shell order-page ui-main">
      <View className="order-header">
        <Button className="quiet control" onClick={() => goBack()}>
          返回菜单
        </Button>
        <View className="ui-h1">我的订单</View>
      </View>
      <View className="live-orders">
        <View className="order-field order-filter">
          <Text>订单状态</Text>
          <Choice
            value={String(filter.value ?? '')}
            options={[['', '全部'], ...Object.entries(orderStatuses)]}
            onChange={(value) => {
              filterOrders(value)
            }}
          />
        </View>
        {loading.value ? (
          <View className="order-note ui-p" role="status">
            正在加载订单…
          </View>
        ) : null}
        {error.value ? (
          <View className="order-error" role="alert">
            {error.value}{' '}
            <Button className="quiet control" onClick={() => load(page.value === 0)}>
              重试
            </Button>
          </View>
        ) : null}
        {!loading.value && !error.value && !orders.value.length ? (
          <View className="order-empty ui-p">暂无订单。</View>
        ) : null}
        {orders.value.length ? (
          <View className="draft-list">
            {orders.value.map((order) => (
              <View className="order-panel order-list-card" key={order.id}>
                <View className="row-container">
                  <View className="ui-h2">
                    {order.orderDishes || order.orderDetailList?.map((item) => item.name).join('、') || '订单'}
                  </View>
                  <View className="order-note ui-p">
                    {order.orderTime} · {orderStatuses[order.status] || '状态待确认'}
                  </View>
                </View>
                <View className="order-actions">
                  <Text className="price ui-strong">¥{formatPrice(Math.round(Number(order.amount) * 100))}</Text>
                  <Button className="quiet control" onClick={() => showOrder(order.id)}>
                    {order.status === 1 ? '查看并支付' : '查看详情'}
                  </Button>
                </View>
              </View>
            ))}
          </View>
        ) : null}
        {orders.value.length < total.value && !error.value ? (
          <Button className="quiet control" disabled={loading.value} onClick={() => load(false)}>
            加载更多
          </Button>
        ) : null}
      </View>
      {process.env.TARO_ENV === 'h5' && drafts.value.length ? (
        <View className="local-drafts" aria-labelledby="draft-title">
          <View className="ui-h2" id="draft-title">
            本机草稿
          </View>
          <View className="order-note ui-p">这些草稿尚未提交。</View>
          <View className="draft-list">
            {drafts.value.map((draft) => (
              <details className="draft" key={draft.id}>
                <summary>
                  <Text>
                    <Text className="ui-strong">{draft.lines.map((line) => line.name).join('、')}</Text>
                    <Text className="ui-small">{dateFormat.format(draft.createdAt)}</Text>
                  </Text>
                  <Text className="draft-amount">
                    <Text className="ui-small">未提交</Text>
                    <Text className="price ui-strong">¥{formatPrice(draft.subtotal)}</Text>
                  </Text>
                </summary>
                <View className="draft-detail">
                  <CartLines lines={draft.lines}></CartLines>
                  <View className="order-fees">
                    <View className="row-container">
                      <View className="ui-dt">收货地址</View>
                      <View className="ui-dd">{draft.address}</View>
                    </View>
                    {draft.remark ? (
                      <View className="row-container">
                        <View className="ui-dt">备注</View>
                        <View className="ui-dd">{draft.remark}</View>
                      </View>
                    ) : null}
                  </View>
                </View>
              </details>
            ))}
          </View>
        </View>
      ) : null}
    </View>
  )
}
