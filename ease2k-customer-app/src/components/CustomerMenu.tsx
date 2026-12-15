import Taro from '@tarojs/taro'
import { View, Button, Text, Image } from '@tarojs/components'
import { useSignals } from '@preact/signals-react/runtime'
import { useComputed, useSignal } from '@preact/signals-react'
import { useEffect } from 'react'
import {
  customerSession,
  logoutPairedSession,
  openMiniProgramLink,
  loginWechat,
  logoutWechat,
} from '../api/customer'
import kitchen from '../assets/customer-kitchen.webp'
import CartLines from './CartLines'
import {
  addItem,
  adjustQuantity,
  cart,
  cartBusy,
  refreshingCart,
  cartCount,
  cartError,
  cartSubtotal,
  clearCart,
  guestCart,
  refreshCart,
  reloadCart,
} from './order-state'
import { fetchMenu, fetchShopStatus, formatPrice, shopStatusError, showShopClosed } from './menu'
import type { Category, MenuItem } from './menu'
import { wechat } from '../api/platform'
import DeliveryPanel from './DeliveryPanel'
import SetmealContents from './SetmealContents'

// 菜单和弹层状态属于当前页面，购物袋与结算页共享。
export default function CustomerMenu() {
  useSignals()

  const categories = useSignal<Category[]>([])
  const items = useSignal<MenuItem[]>([])
  const activeCategory = useSignal<number | null>(null)
  const isOpen = useSignal<boolean | null>(null)
  const busy = useSignal(true)
  const loadError = useSignal(false)
  const checkingCheckout = useSignal(false)
  const returningToGuest = useSignal(false)
  const moreOpen = useSignal(false)
  const selectedItem = useSignal<MenuItem | null>(null)
  const missingImages = useSignal(new Set<string>())
  const bagOpen = useSignal(false)
  const selectedOptions = useSignal<string[]>([])
  const selectedDrinks = useSignal<string[]>([])
  const missingOption = useComputed(
    () =>
      selectedItem.value?.flavors.some((_, index) => !selectedOptions.value[index]) ||
      selectedDrinks.value.some((drink) => !drink),
  )
  const detailPrice = useComputed(
    () =>
      (selectedItem.value?.unitPrice ?? 0) +
      selectedDrinks.value.reduce(
        (sum, name) => sum + (selectedItem.value?.drinks.find((drink) => drink.name === name)?.extraCents ?? 0),
        0,
      ),
  )
  const canCheckout = useComputed(() => cartCount.value > 0 || guestCart.value.length > 0)

  // 仅展示无规格的服务端购物袋行，本机待导入的选品不能直接改数量。
  const plainLines = useComputed(
    () =>
      new Map(
        cart.value
          .filter((line) => line.selection && !line.selection.dishFlavor)
          .map((line) => [line.itemKey, line]),
      ),
  )

  const filteredMenu = useComputed(() =>
    activeCategory.value === null
      ? items.value
      : items.value.filter((item) => item.categoryId === activeCategory.value),
  )
  const shopStatus = useComputed(() =>
    isOpen.value === null ? '营业状态待更新' : isOpen.value ? '营业中' : '已打烊',
  )

  async function load() {
    busy.value = true
    loadError.value = false
    try {
      isOpen.value = await fetchShopStatus().catch(() => null)
      if (isOpen.value === null) return
      if (!isOpen.value) {
        showShopClosed()
        return
      }
      const menu = await fetchMenu()
      categories.value = menu.categories
      items.value = menu.items
      refreshCart(menu.items)
      missingImages.value = new Set()
      if (!categories.value.some((category) => category.id === activeCategory.value)) activeCategory.value = null
    } catch {
      loadError.value = true
    } finally {
      busy.value = false
    }
  }

  function openItem(item: MenuItem) {
    selectedItem.value = item
    selectedOptions.value = item.flavors.map(() => '')
    selectedDrinks.value = Array(item.drinkCount).fill('')
  }

  // 列表操作失败时直接提示，购物袋内仍保留错误详情和刷新入口。
  async function addFromMenu(item: MenuItem, change: 1 | -1 = 1) {
    if (item.flavors.length || item.drinks.length) {
      void openItem(item)
      return
    }
    const line = plainLines.value.get(item.key)
    if (change === -1 && !line) return
    const updated = await (line ? adjustQuantity(line.key, change) : addItem(item))
    if (!updated && cartError.value) Taro.showToast({ title: cartError.value, icon: 'none' })
  }

  async function addSelectedItem() {
    const item = selectedItem.value
    if (!item || missingOption.value) return
    const added = await addItem(
      item,
      item.flavors.map((group, index) => ({
        groupId: group.id,
        value: selectedOptions.value[index],
      })),
      selectedDrinks.value,
    )
    if (added) selectedItem.value = null
  }

  async function checkout() {
    if (!canCheckout.value || cartBusy.value || checkingCheckout.value) return
    checkingCheckout.value = true
    try {
      const open = await fetchShopStatus().catch(() => null)
      bagOpen.value = false
      if (open === null) {
        Taro.showModal({ title: '营业状态查询失败', content: shopStatusError, showCancel: false })
        return
      }
      isOpen.value = open
      if (!open) {
        showShopClosed()
        return
      }
      Taro.navigateTo({ url: '/pages/checkout/index' })
    } finally {
      checkingCheckout.value = false
    }
  }

  function showOrders() {
    Taro.navigateTo({ url: '/pages/orders/index' })
  }

  function showAddresses() {
    Taro.navigateTo({ url: '/pages/address/index' })
  }

  async function returnToGuest() {
    if (returningToGuest.value || cartBusy.value) return
    returningToGuest.value = true
    try {
      await logoutPairedSession()
      await reloadCart(true)
    } finally {
      returningToGuest.value = false
    }
  }

  function confirmClearCart() {
    Taro.showModal({
      title: '清空购物袋',
      content: '将清空当前账号的购物袋。',
      success: (result) => {
        if (result.confirm) void clearCart()
      },
    })
  }

  function backToMenu() {
    activeCategory.value = null
    Taro.pageScrollTo({ scrollTop: 0, duration: 0 })
  }

  // 微信端退出后等待主动登录，网页沿用访客或配对会话。
  async function toggleWechat() {
    if (cartBusy.value) return
    try {
      if (customerSession.value) {
        const result = await Taro.showModal({ title: '退出登录', content: '确认退出当前小程序的登录？' })
        if (result.confirm) await logoutWechat()
      } else {
        await loginWechat()
        await reloadCart()
      }
    } catch (reason) {
      Taro.showToast({ title: reason instanceof Error ? reason.message : '登录失败，请重试', icon: 'none' })
    }
  }
  useEffect(() => {
    void load()
    if (wechat) return
    function outside(event: Event) {
      if (!(event.target as Element)?.closest?.('.account-menu')) moreOpen.value = false
    }
    function escape(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        moreOpen.value = false
        selectedItem.value = null
        bagOpen.value = false
      }
    }
    document.addEventListener('pointerdown', outside)
    document.addEventListener('focusin', outside)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('pointerdown', outside)
      document.removeEventListener('focusin', outside)
      document.removeEventListener('keydown', escape)
    }
  }, [])

  return (
    <View className="customer-h5">
      <View className="topline">
        <View className="shell header">
          <Button className="brand control" onClick={backToMenu}>
            <Text className="mark" aria-hidden="true">
              <Text className="bowl"></Text>
            </Text>
            ease2k-Takeout{' '}
          </Button>
          <View className="customer-actions" aria-label="顾客账号">
            <Button className="quiet control" onClick={showOrders}>
              我的订单
            </Button>
            <View className="account-menu">
              <Button
                className="quiet more-toggle control"
                aria-expanded={moreOpen.value}
                onClick={() => {
                  moreOpen.value = !moreOpen.value
                }}
              >
                更多
              </Button>
              <View
                className={'account-links' + (moreOpen.value ? ' is-open' : '')}
                id="account-links"
                onClick={() => {
                  moreOpen.value = false
                }}
              >
                {/* 更新日志无需登录，访客也可直接查看。 */}
                <Button className="quiet control" onClick={() => Taro.navigateTo({ url: '/pages/changes/index' })}>
                  更新日志
                </Button>
                <Button className="quiet control" onClick={showAddresses}>
                  地址簿
                </Button>
                {wechat ? (
                  <>
                    <Button className="quiet control" onClick={toggleWechat}>
                      {customerSession.value ? '退出登录' : '微信登录'}
                    </Button>
                    {customerSession.value ? (
                      <Button className="quiet control" onClick={openMiniProgramLink}>
                        登录网页版
                      </Button>
                    ) : null}
                  </>
                ) : customerSession.value?.kind === 'paired' || returningToGuest.value ? (
                  <Button
                    className="quiet control"
                    disabled={cartBusy.value || returningToGuest.value}
                    onClick={returnToGuest}
                  >
                    {returningToGuest.value ? '正在退出…' : '返回访客'}
                  </Button>
                ) : (
                  <Button className="quiet control" onClick={openMiniProgramLink}>
                    同步小程序
                  </Button>
                )}
              </View>
            </View>
          </View>
        </View>
      </View>
      <View className="shell ui-main">
        <View className="hero" aria-labelledby="hero-title">
          <Image className="hero-photo ui-img" src={kitchen} mode="aspectFill"></Image>
          <View className="hero-copy">
            <Text className={'status' + (!isOpen.value ? ' status-muted' : '')}>{shopStatus.value}</Text>
            <View className="ui-h1" id="hero-title">
              <Text className="headline-line">今天吃点</Text>
              <Text className="headline-line">热乎的</Text>
            </View>
            {isOpen.value ? <View className="ui-p">在售菜品与套餐</View> : null}
          </View>
        </View>
        <DeliveryPanel embedded></DeliveryPanel>
        {isOpen.value === false ? (
          <View className="menu-message">
            <View className="ui-p" role="status">
              已打烊
            </View>
            <Button className="quiet control" disabled={busy.value} onClick={() => load()}>
              刷新营业状态
            </Button>
          </View>
        ) : isOpen.value === null ? (
          <View className="menu-message">
            {busy.value ? (
              <View className="ui-p" role="status">
                正在查询营业状态…
              </View>
            ) : (
              <>
                <View className="ui-p" role="alert">
                  {shopStatusError}
                </View>
                <Button className="quiet control" onClick={() => load()}>
                  重新加载
                </Button>
              </>
            )}
          </View>
        ) : (
          <View className="ordering-layout">
            <View className="menu" aria-labelledby="menu-heading">
              <View className="section-heading">
                <View className="ui-h2" id="menu-heading">
                  菜单
                </View>
              </View>
              {categories.value.length ? (
                <View className="tabs" aria-label="菜品分类" role="group">
                  <Button
                    className={activeCategory.value === null ? 'tab control active' : 'tab control'}
                    aria-pressed={activeCategory.value === null}
                    onClick={() => {
                      activeCategory.value = null
                    }}
                  >
                    全部
                  </Button>
                  {categories.value.map((category) => (
                    <Button
                      className={activeCategory.value === category.id ? 'tab control active' : 'tab control'}
                      key={category.id}
                      aria-pressed={activeCategory.value === category.id}
                      onClick={() => {
                        activeCategory.value = category.id
                      }}
                    >
                      {category.name}
                    </Button>
                  ))}
                </View>
              ) : null}
              {loadError.value ? (
                <View className="menu-message" role="alert">
                  <View className="ui-p">菜单加载失败。</View>
                  <Button className="quiet control" onClick={() => load()}>
                    重新加载
                  </Button>
                </View>
              ) : busy.value ? (
                <View className="menu-message ui-p" role="status">
                  正在加载菜单…
                </View>
              ) : !filteredMenu.value.length ? (
                <View className="menu-message ui-p">当前分类暂无在售商品。</View>
              ) : (
                <View className="menulist">
                  {filteredMenu.value.map((item) => (
                    <View className="dish" key={item.key}>
                      {item.image && !missingImages.value.has(item.key) ? (
                        <Image
                          className="dish-photo ui-img"
                          src={item.image}
                          mode="aspectFill"
                          onError={() => {
                            missingImages.value = new Set(missingImages.value).add(item.key)
                          }}
                        ></Image>
                      ) : (
                        <View className="dish-photo dish-placeholder" aria-hidden="true">
                          暂无图片
                        </View>
                      )}
                      <View className="dish-info">
                        <View>
                          <View className="dish-name ui-h3">
                            <Button
                              className="control"
                              aria-label={'查看详情：' + item.name}
                              onClick={() => openItem(item)}
                            >
                              {item.name}
                            </Button>
                          </View>
                          {item.description ? <View className="dish-desc ui-p">{item.description}</View> : null}
                          {item.salesLast30Days > 0 ? (
                            <View className="dish-sales ui-p">
                              近 30 天售出 <Text className="ui-strong">{item.salesLast30Days}</Text> 份
                            </View>
                          ) : null}
                        </View>
                        <View className="dish-footer">
                          <Text className="price ui-strong">
                            <Text className="unit">¥</Text>
                            {formatPrice(item.unitPrice)}
                          </Text>
                          {!item.flavors.length && !item.drinks.length && plainLines.value.has(item.key) ? (
                            <View className="quantity">
                              <Button
                                className="control"
                                disabled={refreshingCart.value}
                                aria-label={'减少' + item.name}
                                onClick={() => addFromMenu(item, -1)}
                              >
                                −
                              </Button>
                              <Text>{plainLines.value.get(item.key)?.quantity}</Text>
                              <Button
                                className="details add-icon control"
                                disabled={refreshingCart.value}
                                aria-label={'增加' + item.name}
                                onClick={() => addFromMenu(item)}
                              >
                                +
                              </Button>
                            </View>
                          ) : (
                            <Button
                              className={
                                'details control' +
                                (!item.flavors.length && !item.drinks.length ? ' add-icon' : '')
                              }
                              disabled={refreshingCart.value}
                              aria-label={
                                (item.drinks.length
                                  ? '选饮品：'
                                  : item.flavors.length
                                    ? '选口味：'
                                    : '加入购物袋：') + item.name
                              }
                              onClick={() => addFromMenu(item)}
                            >
                              {item.drinks.length ? '选饮品' : item.flavors.length ? '选口味' : '+'}
                            </Button>
                          )}
                        </View>
                      </View>
                    </View>
                  ))}
                </View>
              )}
            </View>
            <View className="desktop-bag" aria-label="购物袋">
              <View className="bag-heading">
                <View className="ui-h2">购物袋</View>
                <Text className="item-count">{cartCount.value} 件</Text>
              </View>
              {cartCount.value ? (
                <CartLines editable lines={cart.value}></CartLines>
              ) : (
                <View className="bag-empty ui-p">选几道菜，加入购物袋。</View>
              )}
              {customerSession.value && guestCart.value.length ? (
                <View className="order-note ui-p">有本机选品，可在结算时导入。</View>
              ) : null}
              {cartError.value ? (
                <View className="order-error ui-p" role="alert">
                  {cartError.value}{' '}
                  <Button className="quiet control" onClick={() => reloadCart(true)}>
                    刷新购物袋
                  </Button>
                </View>
              ) : null}
              <View className="bag-total" aria-live="polite">
                <Text>菜品小计</Text>
                <Text className="price ui-strong">¥{formatPrice(cartSubtotal.value)}</Text>
              </View>
              <Button
                className="primary control"
                disabled={!canCheckout.value || cartBusy.value || checkingCheckout.value}
                onClick={checkout}
              >
                去结算
              </Button>
              {customerSession.value && cartCount.value ? (
                <Button className="quiet control" disabled={cartBusy.value} onClick={confirmClearCart}>
                  清空购物袋
                </Button>
              ) : null}
            </View>
          </View>
        )}
      </View>
      {isOpen.value ? (
        <View className="mobile-bag">
          <View className="shell mobile-bag-inner">
            <Button
              className="cart-toggle control"
              aria-label="查看购物袋"
              onClick={() => {
                bagOpen.value = true
              }}
            >
              <Text className="bag-icon" aria-hidden="true"></Text>
              <Text className="mobile-bag-info" aria-live="polite">
                <Text className="price ui-strong">¥{formatPrice(cartSubtotal.value)}</Text>
                <Text className="ui-small">
                  {cartCount.value ? '购物袋 · ' + cartCount.value + ' 件' : '购物袋为空'}
                </Text>
              </Text>
            </Button>
            <Button
              className="primary control"
              disabled={!canCheckout.value || cartBusy.value || checkingCheckout.value}
              onClick={checkout}
            >
              去结算
            </Button>
          </View>
        </View>
      ) : null}
      {selectedItem.value ? (
        <View
          className="modal-layer"
          onClick={() => {
            selectedItem.value = null
          }}
        >
          <View className="ui-dialog" onClick={(event) => event.stopPropagation()}>
            <View className="dialog-head">
              <View className="ui-h2" id="dish-name">
                {selectedItem.value.name}
              </View>
              <Button
                className="close control"
                aria-label="关闭"
                onClick={() => {
                  selectedItem.value = null
                }}
              >
                ×
              </Button>
            </View>
            {selectedItem.value.image && !missingImages.value.has(selectedItem.value!.key) ? (
              <Image
                className="detail-photo ui-img"
                src={selectedItem.value.image}
                mode="aspectFill"
                onError={() => {
                  missingImages.value = new Set(missingImages.value).add(selectedItem.value!.key)
                }}
              ></Image>
            ) : null}
            {selectedItem.value.description ? (
              <View className="detail-desc ui-p">{selectedItem.value.description}</View>
            ) : null}
            {wechat && selectedItem.value.kind === 'setmeal' ? (
              <SetmealContents key={selectedItem.value.id} id={selectedItem.value.id} />
            ) : null}
            {selectedItem.value.flavors.map((group, index) => (
              <View className="flavor-field" key={group.id}>
                <View className="ui-legend">{group.name}</View>
                <View className="flavor-options">
                  {group.options.map((option) => (
                    <Button
                      className={
                        'flavor-choice control' + (selectedOptions.value[index] === option ? ' is-selected' : '')
                      }
                      key={option}
                      onClick={() => {
                        selectedOptions.value = selectedOptions.value.map((value, position) =>
                          position === index ? option : value,
                        )
                      }}
                    >
                      {option}
                    </Button>
                  ))}
                </View>
              </View>
            ))}
            {selectedDrinks.value.map((_, index) => (
              <View className="flavor-field" key={'drink-' + index}>
                <View className="ui-legend">
                  {selectedDrinks.value.length === 1 ? '套餐饮品' : '第 ' + (index + 1) + ' 杯饮品'}
                </View>
                <View className="flavor-options">
                  {selectedItem.value!.drinks.map((drink) => (
                    <Button
                      className={
                        'flavor-choice control' +
                        (selectedDrinks.value[index] === drink.name ? ' is-selected' : '')
                      }
                      key={drink.name}
                      onClick={() => {
                        selectedDrinks.value = selectedDrinks.value.map((value, position) =>
                          position === index ? drink.name : value,
                        )
                      }}
                    >
                      {drink.name}
                      {drink.extraCents ? ` +¥${formatPrice(drink.extraCents)}` : ''}
                    </Button>
                  ))}
                </View>
              </View>
            ))}
            {cartError.value ? (
              <View className="order-error ui-p" role="alert">
                {cartError.value}
              </View>
            ) : null}
            <View className="detail-action">
              <Text className="price detail-price ui-strong">
                <Text className="unit">¥</Text>
                {formatPrice(detailPrice.value)}
              </Text>
              <Button
                className="primary control"
                disabled={missingOption.value || cartBusy.value}
                onClick={addSelectedItem}
              >
                加入购物袋
              </Button>
            </View>
          </View>
        </View>
      ) : null}
      {bagOpen.value ? (
        <View
          className="modal-layer"
          onClick={() => {
            bagOpen.value = false
          }}
        >
          <View className="ui-dialog" onClick={(event) => event.stopPropagation()}>
            <View className="dialog-head">
              <View className="ui-h2" id="cart-title">
                购物袋
              </View>
              <Button
                className="close control"
                aria-label="关闭"
                onClick={() => {
                  bagOpen.value = false
                }}
              >
                ×
              </Button>
            </View>
            {cartCount.value ? (
              <CartLines editable lines={cart.value}></CartLines>
            ) : (
              <View className="bag-empty ui-p">选几道菜，加入购物袋。</View>
            )}
            {customerSession.value && guestCart.value.length ? (
              <View className="order-note ui-p">有本机选品，可在结算时导入。</View>
            ) : null}
            {cartError.value ? (
              <View className="order-error ui-p" role="alert">
                {cartError.value}{' '}
                <Button className="quiet control" onClick={() => reloadCart(true)}>
                  刷新购物袋
                </Button>
              </View>
            ) : null}
            <View className="bag-total" aria-live="polite">
              <Text>菜品小计</Text>
              <Text className="price ui-strong">¥{formatPrice(cartSubtotal.value)}</Text>
            </View>
            <Button
              className="primary control"
              disabled={!canCheckout.value || cartBusy.value || checkingCheckout.value}
              onClick={checkout}
            >
              去结算
            </Button>
            {customerSession.value && cartCount.value ? (
              <Button className="quiet control" disabled={cartBusy.value} onClick={confirmClearCart}>
                清空购物袋
              </Button>
            ) : null}
          </View>
        </View>
      ) : null}
    </View>
  )
}
