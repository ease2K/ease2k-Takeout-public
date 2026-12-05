<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ref, watch } from 'vue'
import { customerSession, errorMessage, listOrders, orderStatuses } from '../../api/customer'
import type { CustomerOrder } from '../../api/customer'
import CartLines from '../../components/h5/CartLines.vue'
import { goBack } from '../../components/h5/checkout-data'
import { formatPrice } from '../../components/h5/menu'
import { drafts } from '../../components/h5/order-state'

const nativeButton = 'button'
const orders = ref<CustomerOrder[]>([])
const filter = ref<number>()
const page = ref(0)
const total = ref(0)
const loading = ref(false)
const error = ref('')
const dateFormat = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
let revision = 0

onShow(() => { void load(true) })
watch(() => customerSession.value?.id, (current, previous) => {
  if (previous === undefined || current === previous) return
  orders.value = []
  page.value = 0
  total.value = 0
}, { flush: 'sync' })

async function load(reset: boolean) {
  if (!reset && loading.value) return
  const current = ++revision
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
    if (current !== revision) return
    orders.value = [...orders.value, ...result.records]
    page.value = nextPage
    total.value = result.total
  } catch (reason) {
    if (current === revision) error.value = errorMessage(reason)
  } finally {
    if (current === revision) loading.value = false
  }
}

function filterOrders(value: string) {
  filter.value = value ? Number(value) : undefined
  void load(true)
}

function showOrder(id: number) {
  uni.navigateTo({ url: '/pages/orders/detail?id=' + id })
}
</script>

<template>
  <main class="shell order-page">
    <div class="order-header">
      <component :is="nativeButton" type="button" class="quiet" @click="goBack()">返回菜单</component>
      <h1>我的订单</h1>
    </div>
    <section class="live-orders">
      <component :is="'label'" class="order-field order-filter">
        <span>订单状态</span>
        <component :is="'select'" class="order-input" :value="filter ?? ''" @change="filterOrders(($event.target as HTMLSelectElement).value)">
          <option value="">全部</option>
          <option v-for="(status, key) in orderStatuses" :key="key" :value="key">{{ status }}</option>
        </component>
      </component>
      <p v-if="loading" class="order-note" role="status">正在加载订单…</p>
      <div v-if="error" class="order-error" role="alert">{{ error }} <component :is="nativeButton" type="button" class="quiet" @click="load(page === 0)">重试</component></div>
      <p v-if="!loading && !error && !orders.length" class="order-empty">暂无订单。</p>
      <div v-if="orders.length" class="draft-list">
        <article v-for="order in orders" :key="order.id" class="order-panel order-list-card">
          <div>
            <h2>{{ order.orderDishes || order.orderDetailList?.map(item => item.name).join('、') || '订单' }}</h2>
            <p class="order-note">{{ order.orderTime }} · {{ orderStatuses[order.status] || '状态待确认' }}</p>
          </div>
          <div class="order-actions">
            <strong class="price">¥{{ formatPrice(Math.round(Number(order.amount) * 100)) }}</strong>
            <component :is="nativeButton" type="button" class="quiet" @click="showOrder(order.id)">
              {{ order.status === 1 ? '查看并支付' : '查看详情' }}
            </component>
          </div>
        </article>
      </div>
      <component v-if="orders.length < total && !error" :is="nativeButton" type="button" class="quiet" :disabled="loading" @click="load(false)">加载更多</component>
    </section>
    <section v-if="drafts.length" class="local-drafts" aria-labelledby="draft-title">
      <h2 id="draft-title">本机草稿</h2>
      <p class="order-note">这些草稿尚未提交。</p>
      <div class="draft-list">
        <details v-for="draft in drafts" :key="draft.id" class="draft">
          <summary>
            <span>
              <strong>{{ draft.lines.map(line => line.name).join('、') }}</strong>
              <small>{{ dateFormat.format(draft.createdAt) }}</small>
            </span>
            <span class="draft-amount"><small>未提交</small><strong class="price">¥{{ formatPrice(draft.subtotal) }}</strong></span>
          </summary>
          <div class="draft-detail">
            <CartLines :lines="draft.lines" />
            <dl class="order-fees">
              <div><dt>收货地址</dt><dd>{{ draft.address }}</dd></div>
              <div v-if="draft.remark"><dt>备注</dt><dd>{{ draft.remark }}</dd></div>
            </dl>
          </div>
        </details>
      </div>
    </section>
  </main>
</template>
