<script setup lang="ts">
import { onHide, onLoad, onShow, onUnload } from '@dcloudio/uni-app'
import { computed, ref, watch } from 'vue'
import { cancelOrder, customerSession, errorMessage, getOrder, orderStatuses, payOrder, remindOrder, repeatOrder } from '../../api/customer'
import type { CustomerOrder } from '../../api/customer'
import CartLines from '../../components/h5/CartLines.vue'
import { goBack, paymentTimeLeft } from '../../components/h5/checkout-data'
import { formatPrice } from '../../components/h5/menu'
import { reloadCart } from '../../components/h5/order-state'

const nativeButton = 'button'
const id = ref(0)
const order = ref<CustomerOrder>()
const loading = ref(false)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const now = ref(Date.now())
let timer: ReturnType<typeof setInterval> | undefined

const timeLeft = computed(() => order.value?.status === 1 ? paymentTimeLeft(order.value.orderTime, now.value) : null)
const canPay = computed(() => order.value?.status === 1 && order.value.payStatus === 0 && timeLeft.value !== 0)
const status = computed(() => order.value?.status === 1 && timeLeft.value === 0 ? '支付已超时' : orderStatuses[order.value?.status ?? 0] || '状态待确认')
const countdown = computed(() => {
  const seconds = timeLeft.value ?? 0
  return Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0')
})
const lines = computed(() => (order.value?.orderDetailList ?? []).map(item => ({
  key: String(item.id), itemKey: '', name: item.name, displayFlavor: item.dishFlavor,
  quantity: item.number, unitPrice: Math.round(Number(item.amount) * 100), options: [],
})))

onLoad(query => { id.value = Number(query?.id) })
onShow(() => {
  now.value = Date.now()
  clearInterval(timer)
  timer = setInterval(() => { now.value = Date.now() }, 1000)
  void load()
})
onHide(() => clearInterval(timer))
onUnload(() => clearInterval(timer))
watch(() => customerSession.value?.id, () => { order.value = undefined }, { flush: 'sync' })

async function load(showError = true) {
  if (!Number.isSafeInteger(id.value) || id.value <= 0) {
    error.value = '订单号无效。'
    return false
  }
  loading.value = true
  if (showError) error.value = ''
  try {
    order.value = await getOrder(id.value)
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
    if (await load(false) && order.value?.payStatus === 1) notice.value = '订单已支付。'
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
  uni.showModal({ title: '取消订单', content: '确定取消此订单？', success: result => {
    if (result.confirm) void action(() => cancelOrder(id.value), '订单已取消。')
  } })
}

function confirmRepeat() {
  uni.showModal({ title: '再来一单', content: '上次订单的商品将替换当前账号的购物袋。', success: result => {
    if (result.confirm) void action(async () => {
      await repeatOrder(id.value)
      await reloadCart()
      uni.reLaunch({ url: '/pages/index/index' })
    }, '已加入购物袋。')
  } })
}
</script>

<template>
  <main class="shell order-page">
    <div class="order-header">
      <component :is="nativeButton" type="button" class="quiet" :disabled="busy" @click="goBack('/pages/orders/index')">返回</component>
      <h1>订单详情</h1>
    </div>
    <p v-if="loading" class="order-note" role="status">正在加载订单…</p>
    <p v-if="notice" class="order-notice" role="status">{{ notice }}</p>
    <div v-if="error" class="order-error checkout-alert" role="alert">
      {{ error }} <component :is="nativeButton" type="button" class="quiet" :disabled="loading || busy" @click="load()">刷新订单</component>
    </div>
    <div v-if="order" class="checkout-layout">
      <section class="order-panel">
        <h2>{{ status }}</h2>
        <p v-if="canPay && timeLeft !== null" class="order-note">剩余支付时间 {{ countdown }}</p>
        <dl class="order-fees">
          <div><dt>订单号</dt><dd>{{ order.number }}</dd></div>
          <div><dt>下单时间</dt><dd>{{ order.orderTime }}</dd></div>
          <div><dt>收货地址</dt><dd>{{ order.address }}</dd></div>
          <div v-if="order.consignee || order.phone"><dt>收货人</dt><dd>{{ order.consignee }} {{ order.phone }}</dd></div>
          <div><dt>配送时间</dt><dd>{{ order.deliveryStatus === 1 ? '立即配送' : order.estimatedDeliveryTime }}</dd></div>
          <div><dt>餐具</dt><dd>{{ order.tablewareStatus === 1 ? '按餐量提供' : order.tablewareNumber ? order.tablewareNumber + ' 份' : '无需餐具' }}</dd></div>
          <div v-if="order.remark"><dt>备注</dt><dd>{{ order.remark }}</dd></div>
        </dl>
      </section>
      <section class="order-panel">
        <h2>订单明细</h2>
        <CartLines :lines="lines" />
        <dl class="order-fees">
          <div><dt>配送费</dt><dd>¥6.00</dd></div>
          <div><dt>打包费</dt><dd>¥{{ formatPrice(order.packAmount * 100) }}</dd></div>
        </dl>
        <div class="bag-total"><span>{{ canPay ? '待支付' : '订单金额' }}</span><strong class="price">¥{{ formatPrice(Math.round(Number(order.amount) * 100)) }}</strong></div>
        <component v-if="canPay" :is="nativeButton" type="button" class="primary" :disabled="busy || loading" @click="pay">模拟支付</component>
        <div class="order-actions">
          <component v-if="order.status === 2" :is="nativeButton" type="button" class="quiet" :disabled="busy || loading" @click="action(() => remindOrder(id), '已提醒商家。')">催单</component>
          <component v-if="order.status === 1 || order.status === 2" :is="nativeButton" type="button" class="quiet" :disabled="busy || loading" @click="confirmCancel">取消订单</component>
          <component v-if="order.status === 5 || order.status === 6" :is="nativeButton" type="button" class="quiet" :disabled="busy || loading" @click="confirmRepeat">再来一单</component>
        </div>
      </section>
    </div>
  </main>
</template>
