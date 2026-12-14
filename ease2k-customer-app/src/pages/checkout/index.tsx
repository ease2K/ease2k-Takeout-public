import Taro, { useDidShow, useDidHide, useUnload } from '@tarojs/taro'
import { View, Button, Text, Textarea } from '@tarojs/components'
import { useSignals } from '@preact/signals-react/runtime'
import { useComputed, useSignal } from '@preact/signals-react'
import { useRef } from 'react'
import CartLines from '../../components/CartLines'
import {
  addressText,
  customerSession,
  CustomerApiError,
  errorMessage,
  listAddresses,
  submitOrder,
} from '../../api/customer'
import type { Address } from '../../api/customer'
import { businessDateTime, checkoutAddressId, deliverySlots, goBack } from '../../components/checkout-data'
import { fetchMenu, fetchShopStatus, formatPrice, shopStatusError, showShopClosed } from '../../components/menu'
import {
  cart,
  cartBusy,
  cartCount,
  cartError,
  cartReady,
  cartSubtotal,
  guestCart,
  importGuestCart,
  reloadCart,
} from '../../components/order-state'
import Choice from '../../components/Choice'
import { useCustomerChange } from '../../api/useCustomerChange'

// 每次返回结算页都重新核对地址和购物袋。
export default function CheckoutPage() {
  useSignals()

  const deliveryFee = 600
  const addresses = useSignal<Address[]>([])
  const addressLoaded = useSignal(false)
  const remark = useSignal('')
  const delivery = useSignal('')
  const tableware = useSignal('none')
  const now = useSignal(Date.now())
  const slots = useComputed(() => deliverySlots(now.value))
  const loading = useSignal(false)
  const shopOpen = useSignal(false)
  const importing = useSignal(false)
  const submitting = useSignal(false)
  const error = useSignal('')
  const selectedAddress = useComputed(
    () =>
      addresses.value.find((address) => address.id === checkoutAddressId.value) ??
      addresses.value.find((address) => address.isDefault === 1) ??
      (addresses.value.length === 1 ? addresses.value[0] : undefined),
  )
  const total = useComputed(() => cartSubtotal.value + deliveryFee + cartCount.value * 100)
  const timer = useRef<ReturnType<typeof setInterval>>()

  useDidShow(() => {
    now.value = Date.now()
    clearInterval(timer.current)
    timer.current = setInterval(() => {
      now.value = Date.now()
    }, 15_000)
    void load()
  })
  useDidHide(() => clearInterval(timer.current))
  useUnload(() => clearInterval(timer.current))
  useCustomerChange(() => {
    addresses.value = []
    addressLoaded.value = false
  })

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
        Taro.reLaunch({ url: '/pages/index/index', fail: showShopClosed })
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
    Taro.navigateTo({ url: '/pages/address/index?select=1' })
  }

  function showOrders() {
    Taro.navigateTo({ url: '/pages/orders/index' })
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
    return JSON.stringify(
      cart.value
        .map((line) => [line.key, line.quantity, line.unitPrice])
        .sort((a, b) => String(a[0]).localeCompare(String(b[0]))),
    )
  }

  // 重新读取购物袋并核对价格、数量和预约时间后提交。
  async function submit() {
    if (
      !shopOpen.value ||
      submitting.value ||
      importing.value ||
      loading.value ||
      !cartReady.value ||
      !addressLoaded.value ||
      !cartCount.value
    )
      return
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
      if (!(await reloadCart())) return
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
      const tablewareNumber =
        tableware.value === 'by-meal' ? cartCount.value : tableware.value === 'none' ? 0 : Number(tableware.value)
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
      Taro.redirectTo({
        url: '/pages/orders/detail?id=' + order.id,
        fail: () => {
          Taro.reLaunch({ url: '/pages/orders/index' })
        },
      })
    } catch (reason) {
      error.value =
        requested && !(reason instanceof CustomerApiError)
          ? '暂时无法确认提交结果，请先到「我的订单」核对，再决定是否重试。'
          : errorMessage(reason)
      if (requested) await reloadCart()
    } finally {
      submitting.value = false
    }
  }

  return (
    <View className="shell order-page ui-main">
      <View className="order-header">
        <Button className="quiet control" disabled={submitting.value} onClick={() => goBack()}>
          返回菜单
        </Button>
        <View className="ui-h1">确认订单</View>
      </View>
      {shopOpen.value && guestCart.value.length ? (
        <View className="order-panel import-panel">
          <View className="ui-p">
            此浏览器还有 {guestCart.value.reduce((sum, item) => sum + item.quantity, 0)}{' '}
            件选品。导入时，同规格商品保留两边较大的数量。
          </View>
          <Button
            className="quiet control"
            disabled={
              !customerSession.value || loading.value || importing.value || cartBusy.value || submitting.value
            }
            onClick={importSelections}
          >
            {importing.value ? '正在导入…' : '导入本机选品'}
          </Button>
        </View>
      ) : null}
      {loading.value ? (
        <View className="order-note ui-p" role="status">
          {shopOpen.value ? '正在读取地址簿和购物袋…' : '正在查询营业状态…'}
        </View>
      ) : null}
      {error.value || cartError.value ? (
        <View className="order-error checkout-alert" role="alert">
          {error.value || cartError.value}{' '}
          {!cartReady.value || !addressLoaded.value ? (
            <Button className="quiet control" disabled={loading.value || cartBusy.value} onClick={() => load()}>
              重新加载
            </Button>
          ) : null}
          <Button className="quiet control" onClick={showOrders}>
            我的订单
          </Button>
        </View>
      ) : null}
      {shopOpen.value && !loading.value && cartReady.value && !cartCount.value ? (
        <View className="order-empty ui-p">购物袋是空的，返回菜单选品后再下单。</View>
      ) : null}
      {shopOpen.value && cartCount.value ? (
        <View className="checkout-layout">
          <View className="order-panel" aria-labelledby="delivery-title">
            <View className="ui-h2" id="delivery-title">
              收货信息
            </View>
            <View className="checkout-address">
              {selectedAddress.value ? (
                <View className="row-container">
                  <View className="ui-p">
                    <Text className="ui-strong">{selectedAddress.value.consignee}</Text>{' '}
                    {selectedAddress.value.phone}
                  </View>
                  <View className="ui-p">{addressText(selectedAddress.value)}</View>
                </View>
              ) : null}
              <Button className="quiet control" disabled={submitting.value} onClick={pickAddress}>
                {selectedAddress.value ? '更换地址' : '选择收货地址'}
              </Button>
            </View>
            <View className="order-field">
              <Text>配送时间</Text>
              <Choice
                disabled={submitting.value}
                value={String(delivery.value)}
                options={[['', '立即配送'], ...slots.value.map((slot) => [slot.value, slot.label])]}
                onChange={(value) => {
                  delivery.value = value
                }}
              />
            </View>
            <View className="order-field">
              <Text>餐具份数</Text>
              <Choice
                disabled={submitting.value}
                value={String(tableware.value)}
                options={[
                  ['none', '无需餐具'],
                  ['by-meal', '按餐量提供'],
                  ...Array.from({ length: 10 }, (_, i) => [String(i + 1), i + 1 + ' 份']),
                ]}
                onChange={(value) => {
                  tableware.value = value
                }}
              />
            </View>
            <View className="order-field">
              <Text>备注（选填）</Text>
              <Textarea
                className="order-input order-remark"
                placeholder="如少盐、不要葱"
                maxlength={120}
                value={remark.value}
                disabled={submitting.value}
                onInput={(event) => {
                  remark.value = event.detail.value
                }}
              ></Textarea>
            </View>
          </View>
          <View className="order-panel" aria-labelledby="summary-title">
            <View className="ui-h2" id="summary-title">
              订单明细
            </View>
            <CartLines lines={cart.value}></CartLines>
            <View className="order-fees">
              <View className="row-container">
                <View className="ui-dt">菜品小计</View>
                <View className="ui-dd">¥{formatPrice(cartSubtotal.value)}</View>
              </View>
              <View className="row-container">
                <View className="ui-dt">配送费</View>
                <View className="ui-dd">¥{formatPrice(deliveryFee)}</View>
              </View>
              <View className="row-container">
                <View className="ui-dt">打包费</View>
                <View className="ui-dd">¥{formatPrice(cartCount.value * 100)}</View>
              </View>
            </View>
            {process.env.TARO_ENV === 'weapp' ? (
              <View className="order-note">如需发票，请联系商家提供。</View>
            ) : null}
            <View className="bag-total">
              <Text>合计</Text>
              <Text className="price ui-strong">¥{formatPrice(total.value)}</Text>
            </View>
            <Button
              className="primary control"
              onClick={submit}
              disabled={
                loading.value ||
                importing.value ||
                submitting.value ||
                cartBusy.value ||
                !cartReady.value ||
                !addressLoaded.value
              }
            >
              {submitting.value ? '正在提交…' : '提交订单'}
            </Button>
          </View>
        </View>
      ) : null}
    </View>
  )
}
