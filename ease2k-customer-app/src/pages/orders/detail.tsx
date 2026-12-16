import Taro, { useLoad, useDidShow, useDidHide, useUnload } from '@tarojs/taro'
import { View, Button, Text } from '@tarojs/components'
import { useSignals } from '@preact/signals-react/runtime'
import { useComputed, useSignal } from '@preact/signals-react'
import { useRef } from 'react'
import {
  cancelOrder,
  errorMessage,
  getOrder,
  getOrderTimeline,
  orderStatuses,
  payOrder,
  remindOrder,
  repeatOrder,
} from '../../api/customer'
import type { CustomerOrder } from '../../api/customer'
import type { OrderEvent } from '../../api/customer'
import CartLines from '../../components/CartLines'
import { goBack, paymentTimeLeft } from '../../components/checkout-data'
import { formatPrice } from '../../components/menu'
import { reloadCart } from '../../components/order-state'
import { useCustomerChange } from '../../api/useCustomerChange'

// 按事件语义展示，拒单与普通取消对应相同的订单终态。
const eventLabels: Record<string, string> = {
  ORDER_CREATED: '提交订单', ORDER_PAID: '支付成功', ORDER_CONFIRMED: '商家接单',
  ORDER_DELIVERING: '开始派送', ORDER_COMPLETED: '订单完成', ORDER_REJECTED: '商家拒单', ORDER_CANCELLED: '订单取消',
}

// 仅页面可见时更新支付倒计时。
export default function OrderDetail() {
  useSignals()

  const id = useSignal(0)
  const order = useSignal<CustomerOrder>()
  const timeline = useSignal<OrderEvent[]>([])
  const loading = useSignal(false)
  const busy = useSignal(false)
  const error = useSignal('')
  const notice = useSignal('')
  const now = useSignal(Date.now())
  const timer = useRef<ReturnType<typeof setInterval>>()

  const timeLeft = useComputed(() =>
    order.value?.status === 1 ? paymentTimeLeft(order.value.orderTime, now.value) : null,
  )
  const canPay = useComputed(
    () => order.value?.status === 1 && order.value.payStatus === 0 && timeLeft.value !== 0,
  )
  const status = useComputed(() =>
    order.value?.status === 1 && timeLeft.value === 0
      ? '支付已超时'
      : orderStatuses[order.value?.status ?? 0] || '状态待确认',
  )
  const countdown = useComputed(() => {
    const seconds = timeLeft.value ?? 0
    return Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0')
  })
  const lines = useComputed(() =>
    (order.value?.orderDetailList ?? []).map((item) => ({
      key: String(item.id),
      itemKey: '',
      name: item.name,
      displayFlavor: item.dishFlavor,
      quantity: item.number,
      unitPrice: Math.round(Number(item.amount) * 100),
      options: [],
    })),
  )

  useLoad((query) => {
    id.value = Number(query?.id)
  })
  useDidShow(() => {
    now.value = Date.now()
    clearInterval(timer.current)
    timer.current = setInterval(() => {
      now.value = Date.now()
    }, 1000)
    void load()
  })
  useDidHide(() => clearInterval(timer.current))
  useUnload(() => clearInterval(timer.current))
  useCustomerChange(() => {
    timeline.value = []
    order.value = undefined
  })

  async function load(showError = true) {
    if (!Number.isSafeInteger(id.value) || id.value <= 0) {
      error.value = '订单号无效。'
      return false
    }
    loading.value = true
    if (showError) error.value = ''
    try {
      order.value = await getOrder(id.value)
      // 时间线异步到达，加载失败不阻塞支付或取消。
      const current = order.value
      timeline.value = []
      void getOrderTimeline(current.id).then((events) => {
        if (current === order.value) timeline.value = events
      }).catch(() => undefined)
      return true
    } catch (reason) {
      if (showError) error.value = errorMessage(reason)
      return false
    } finally {
      loading.value = false
    }
  }

  async function pay() {
    const current = order.value
    if (!current || !canPay.value || busy.value) return
    busy.value = true
    notice.value = ''
    error.value = ''
    try {
      await payOrder(current.number)
      notice.value = '模拟支付成功。'
      await load()
    } catch (reason) {
      if ((await load(false)) && order.value?.payStatus === 1) notice.value = '订单已支付。'
      else error.value = errorMessage(reason)
    } finally {
      busy.value = false
    }
  }

  async function action(operation: () => Promise<void>, message: string) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    notice.value = ''
    try {
      await operation()
      notice.value = message
      await load()
    } catch (reason) {
      error.value = errorMessage(reason)
    } finally {
      busy.value = false
    }
  }

  function confirmCancel() {
    Taro.showModal({
      title: '取消订单',
      content: '确定取消此订单？',
      success: (result) => {
        if (result.confirm) void action(() => cancelOrder(id.value), '订单已取消。')
      },
    })
  }

  function confirmRepeat() {
    Taro.showModal({
      title: '再来一单',
      content: '上次订单的商品将替换当前账号的购物袋。',
      success: (result) => {
        if (result.confirm)
          void action(async () => {
            await repeatOrder(id.value)
            await reloadCart()
            Taro.reLaunch({ url: '/pages/index/index' })
          }, '已加入购物袋。')
      },
    })
  }

  return (
    <View className="shell order-page ui-main">
      <View className="order-header">
        <Button className="quiet control" disabled={busy.value} onClick={() => goBack('/pages/orders/index')}>
          返回
        </Button>
        <View className="ui-h1">订单详情</View>
      </View>
      {loading.value ? (
        <View className="order-note ui-p" role="status">
          正在加载订单…
        </View>
      ) : null}
      {notice.value ? (
        <View className="order-notice ui-p" role="status">
          {notice.value}
        </View>
      ) : null}
      {error.value ? (
        <View className="order-error checkout-alert" role="alert">
          {error.value}{' '}
          <Button className="quiet control" disabled={loading.value || busy.value} onClick={() => load()}>
            刷新订单
          </Button>
        </View>
      ) : null}
      {order.value ? (
        <View className="checkout-layout">
          <View className="order-panel">
            <View className="ui-h2">{status.value}</View>
            {canPay.value && timeLeft.value !== null ? (
              <View className="order-note ui-p">剩余支付时间 {countdown.value}</View>
            ) : null}
            {timeline.value.length ? <View className="order-fees">
              <View className="ui-h2">订单进度</View>
              {timeline.value.map((event) => (
                <View key={event.eventType} className="row-container">
                  <View className="ui-dt">{eventLabels[event.eventType] ?? '状态更新'}</View>
                  <View className="ui-dd">{event.occurredAt.replace('T', ' ')}</View>
                </View>
              ))}
            </View> : null}
            <View className="order-fees">
              <View className="row-container">
                <View className="ui-dt">订单号</View>
                <View className="ui-dd">{order.value.number}</View>
              </View>
              <View className="row-container">
                <View className="ui-dt">下单时间</View>
                <View className="ui-dd">{order.value.orderTime}</View>
              </View>
              <View className="row-container">
                <View className="ui-dt">收货地址</View>
                <View className="ui-dd">{order.value.address}</View>
              </View>
              {order.value.consignee || order.value.phone ? (
                <View className="row-container">
                  <View className="ui-dt">收货人</View>
                  <View className="ui-dd">
                    {order.value.consignee} {order.value.phone}
                  </View>
                </View>
              ) : null}
              <View className="row-container">
                <View className="ui-dt">配送时间</View>
                <View className="ui-dd">
                  {order.value.deliveryStatus === 1 ? '立即配送' : order.value.estimatedDeliveryTime}
                </View>
              </View>
              <View className="row-container">
                <View className="ui-dt">餐具</View>
                <View className="ui-dd">
                  {order.value.tablewareStatus === 1
                    ? '按餐量提供'
                    : order.value.tablewareNumber
                      ? order.value.tablewareNumber + ' 份'
                      : '无需餐具'}
                </View>
              </View>
              {order.value.remark ? (
                <View className="row-container">
                  <View className="ui-dt">备注</View>
                  <View className="ui-dd">{order.value.remark}</View>
                </View>
              ) : null}
            </View>
          </View>
          <View className="order-panel">
            <View className="ui-h2">订单明细</View>
            <CartLines lines={lines.value}></CartLines>
            <View className="order-fees">
              <View className="row-container">
                <View className="ui-dt">配送费</View>
                <View className="ui-dd">¥6.00</View>
              </View>
              <View className="row-container">
                <View className="ui-dt">打包费</View>
                <View className="ui-dd">¥{formatPrice(order.value.packAmount * 100)}</View>
              </View>
            </View>
            <View className="bag-total">
              <Text>{canPay.value ? '待支付' : '订单金额'}</Text>
              <Text className="price ui-strong">¥{formatPrice(Math.round(Number(order.value.amount) * 100))}</Text>
            </View>
            {canPay.value ? (
              <Button className="primary control" disabled={busy.value || loading.value} onClick={pay}>
                模拟支付
              </Button>
            ) : null}
            <View className="order-actions">
              {order.value.status === 2 ? (
                <Button
                  className="quiet control"
                  disabled={busy.value || loading.value}
                  onClick={() => {
                    action(() => remindOrder(id.value), '已提醒商家。')
                  }}
                >
                  催单
                </Button>
              ) : null}
              {order.value.status === 1 || order.value.status === 2 ? (
                <Button className="quiet control" disabled={busy.value || loading.value} onClick={confirmCancel}>
                  取消订单
                </Button>
              ) : null}
              {order.value.status === 5 || order.value.status === 6 ? (
                <Button className="quiet control" disabled={busy.value || loading.value} onClick={confirmRepeat}>
                  再来一单
                </Button>
              ) : null}
            </View>
          </View>
        </View>
      ) : null}
    </View>
  )
}
