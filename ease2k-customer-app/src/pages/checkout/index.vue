<script setup lang="ts">
import { onHide, onShow, onUnload } from '@dcloudio/uni-app'
import { computed, ref, watch } from 'vue'
import CartLines from '../../components/h5/CartLines.vue'
import { addressText, customerSession, CustomerApiError, errorMessage, listAddresses, submitOrder } from '../../api/customer'
import type { Address } from '../../api/customer'
import { businessDateTime, checkoutAddressId, deliverySlots, goBack } from '../../components/h5/checkout-data'
import { fetchMenu, fetchShopStatus, formatPrice, shopStatusError, showShopClosed } from '../../components/h5/menu'
import { cart, cartBusy, cartCount, cartError, cartReady, cartSubtotal, guestCart, importGuestCart, reloadCart } from '../../components/h5/order-state'

const nativeButton = 'button'
const deliveryFee = 600
const addresses = ref<Address[]>([])
const addressLoaded = ref(false)
const remark = ref('')
const delivery = ref('')
const tableware = ref('none')
const now = ref(Date.now())
const slots = computed(() => deliverySlots(now.value))
const loading = ref(false)
const shopOpen = ref(false)
const importing = ref(false)
const submitting = ref(false)
const error = ref('')
const selectedAddress = computed(() => addresses.value.find(address => address.id === checkoutAddressId.value)
  ?? addresses.value.find(address => address.isDefault === 1) ?? (addresses.value.length === 1 ? addresses.value[0] : undefined))
const total = computed(() => cartSubtotal.value + deliveryFee + cartCount.value * 100)
let timer: ReturnType<typeof setInterval> | undefined

onShow(() => {
  now.value = Date.now()
  clearInterval(timer)
  timer = setInterval(() => { now.value = Date.now() }, 15_000)
  void load()
})
onHide(() => clearInterval(timer))
onUnload(() => clearInterval(timer))
watch(() => customerSession.value?.id, () => {
  addresses.value = []
  addressLoaded.value = false
}, { flush: 'sync' })

async function load() {
  if (loading.value) return
  loading.value = true
  shopOpen.value = false
  addressLoaded.value = false
  error.value = ''
  try {
    const open = await fetchShopStatus().catch(() => null)
    if (open === null) {
      error.value = shopStatusError
      return
    }
    if (!open) {
      error.value = '本店已打烊，暂时无法下单。'
      uni.reLaunch({ url: '/pages/index/index', fail: showShopClosed })
      return
    }
    shopOpen.value = true
    const [addressResult] = await Promise.allSettled([listAddresses(), reloadCart()])
    if (addressResult.status === 'rejected') throw addressResult.reason
    addresses.value = addressResult.value
    addressLoaded.value = true
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

function pickAddress() {
  uni.navigateTo({ url: '/pages/address/index?select=1' })
}

function showOrders() {
  uni.navigateTo({ url: '/pages/orders/index' })
}

async function importSelections() {
  if (!shopOpen.value || importing.value || submitting.value) return
  importing.value = true
  error.value = ''
  try {
    await importGuestCart((await fetchMenu()).items)
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    importing.value = false
  }
}

function cartSnapshot() {
  return JSON.stringify(cart.value.map(line => [line.key, line.quantity, line.unitPrice]).sort((a, b) => String(a[0]).localeCompare(String(b[0]))))
}

async function submit() {
  if (!shopOpen.value || submitting.value || importing.value || loading.value || !cartReady.value || !addressLoaded.value || !cartCount.value) return
  const address = selectedAddress.value
  if (!address) {
    error.value = '请选择收货地址。'
    return
  }
  if (delivery.value && delivery.value <= businessDateTime()) {
    error.value = '预约时间已过，请重新选择配送时间。'
    return
  }

  error.value = ''
  submitting.value = true
  let requested = false
  try {
    const selected = cartSnapshot()
    if (!await reloadCart()) return
    if (selected !== cartSnapshot()) {
      error.value = '购物袋已更新，请核对商品后重新提交。'
      return
    }
    const currentTime = businessDateTime()
    if (delivery.value && delivery.value <= currentTime) {
      error.value = '预约时间已过，请重新选择配送时间。'
      return
    }
    const estimatedDeliveryTime = delivery.value || currentTime
    const tablewareNumber = tableware.value === 'by-meal' ? cartCount.value : tableware.value === 'none' ? 0 : Number(tableware.value)
    requested = true
    const order = await submitOrder({
      addressBookId: address.id,
      remark: remark.value.trim(),
      estimatedDeliveryTime,
      deliveryStatus: delivery.value ? 0 : 1,
      tablewareStatus: tableware.value === 'by-meal' ? 1 : 0,
      tablewareNumber,
      packAmount: cartCount.value,
      amount: total.value / 100,
    })
    checkoutAddressId.value = null
    void reloadCart()
    uni.redirectTo({ url: '/pages/orders/detail?id=' + order.id, fail: () => {
      uni.reLaunch({ url: '/pages/orders/index' })
    } })
  } catch (reason) {
    error.value = requested && !(reason instanceof CustomerApiError)
      ? '暂时无法确认提交结果，请先到「我的订单」核对，再决定是否重试。'
      : errorMessage(reason)
    if (requested) await reloadCart()
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <main class="shell order-page">
    <div class="order-header">
      <component :is="nativeButton" type="button" class="quiet" :disabled="submitting" @click="goBack()">返回菜单</component>
      <h1>确认订单</h1>
    </div>

    <section v-if="shopOpen && guestCart.length" class="order-panel import-panel">
      <p>此浏览器还有 {{ guestCart.reduce((sum, item) => sum + item.quantity, 0) }} 件选品。导入时，同规格商品保留两边较大的数量。</p>
      <component :is="nativeButton" type="button" class="quiet" :disabled="!customerSession || loading || importing || cartBusy || submitting" @click="importSelections">
        {{ importing ? '正在导入…' : '导入本机选品' }}
      </component>
    </section>
    <p v-if="loading" class="order-note" role="status">{{ shopOpen ? '正在读取地址簿和购物袋…' : '正在查询营业状态…' }}</p>
    <div v-if="error || cartError" class="order-error checkout-alert" role="alert">
      {{ error || cartError }}
      <component v-if="!cartReady || !addressLoaded" :is="nativeButton" type="button" class="quiet" :disabled="loading || cartBusy" @click="load">重新加载</component>
      <component :is="nativeButton" type="button" class="quiet" @click="showOrders">我的订单</component>
    </div>
    <p v-if="shopOpen && !loading && cartReady && !cartCount" class="order-empty">购物袋是空的，返回菜单选品后再下单。</p>

    <component v-if="shopOpen && cartCount" :is="'form'" class="checkout-layout" @submit.prevent="submit">
      <section class="order-panel" aria-labelledby="delivery-title">
        <h2 id="delivery-title">收货信息</h2>
        <div class="checkout-address">
          <div v-if="selectedAddress">
            <p><strong>{{ selectedAddress.consignee }}</strong> {{ selectedAddress.phone }}</p>
            <p>{{ addressText(selectedAddress) }}</p>
          </div>
          <component :is="nativeButton" type="button" class="quiet" :disabled="submitting" @click="pickAddress">
            {{ selectedAddress ? '更换地址' : '选择收货地址' }}
          </component>
        </div>
        <component :is="'label'" class="order-field">
          <span>配送时间</span>
          <component :is="'select'" class="order-input" :value="delivery" :disabled="submitting" @change="delivery = ($event.target as HTMLSelectElement).value">
            <option value="">立即配送</option>
            <option v-for="slot in slots" :key="slot.value" :value="slot.value">{{ slot.label }}</option>
          </component>
        </component>
        <component :is="'label'" class="order-field">
          <span>餐具份数</span>
          <component :is="'select'" class="order-input" :value="tableware" :disabled="submitting" @change="tableware = ($event.target as HTMLSelectElement).value">
            <option value="none">无需餐具</option>
            <option value="by-meal">按餐量提供</option>
            <option v-for="count in 10" :key="count" :value="String(count)">{{ count }} 份</option>
          </component>
        </component>
        <component :is="'label'" class="order-field">
          <span>备注（选填）</span>
          <component :is="'textarea'" class="order-input order-remark" rows="3" maxlength="120" placeholder="如少盐、不要葱" :value="remark" :disabled="submitting" @input="remark = ($event.target as HTMLTextAreaElement).value" />
        </component>
      </section>

      <section class="order-panel" aria-labelledby="summary-title">
        <h2 id="summary-title">订单明细</h2>
        <CartLines :lines="cart" />
        <dl class="order-fees">
          <div><dt>菜品小计</dt><dd>¥{{ formatPrice(cartSubtotal) }}</dd></div>
          <div><dt>配送费</dt><dd>¥{{ formatPrice(deliveryFee) }}</dd></div>
          <div><dt>打包费</dt><dd>¥{{ formatPrice(cartCount * 100) }}</dd></div>
        </dl>
        <div class="bag-total"><span>合计</span><strong class="price">¥{{ formatPrice(total) }}</strong></div>
        <component :is="nativeButton" type="submit" class="primary" :disabled="loading || importing || submitting || cartBusy || !cartReady || !addressLoaded">
          {{ submitting ? '正在提交…' : '提交订单' }}
        </component>
      </section>
    </component>
  </main>
</template>
