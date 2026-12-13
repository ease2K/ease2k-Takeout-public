<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { customerSession, logoutPairedSession, openMiniProgramLink } from '../../api/customer'
import kitchen from '../../assets/customer-kitchen.webp'
import CartLines from './CartLines.vue'
import { addItem, cart, cartBusy, refreshingCart, cartCount, cartError, cartSubtotal, clearCart, guestCart, refreshCart, reloadCart } from './order-state'
import { fetchMenu, fetchShopStatus, formatPrice, shopStatusError, showShopClosed } from './menu'
import type { Category, MenuItem } from './menu'

// Render native H5 buttons instead of uni-button custom elements.
const nativeButton = 'button'

const categories = ref<Category[]>([])
const items = ref<MenuItem[]>([])
const activeCategory = ref<number | null>(null)
const isOpen = ref<boolean | null>(null)
const busy = ref(true)
const loadError = ref(false)
const checkingCheckout = ref(false)
const returningToGuest = ref(false)
const selectedItem = ref<MenuItem | null>(null)
const missingImages = ref(new Set<string>())
const dishDialog = ref<HTMLDialogElement>()
const cartDialog = ref<HTMLDialogElement>()
const selectedOptions = ref<string[]>([])
const selectedDrinks = ref<string[]>([])
const missingOption = computed(() => selectedItem.value?.flavors.some((_, index) => !selectedOptions.value[index])
  || selectedDrinks.value.some(drink => !drink))
const detailPrice = computed(() => (selectedItem.value?.unitPrice ?? 0)
  + selectedDrinks.value.reduce((sum, name) => sum + (selectedItem.value?.drinks.find(drink => drink.name === name)?.extraCents ?? 0), 0))
const canCheckout = computed(() => cartCount.value > 0 || guestCart.value.length > 0)

const filteredMenu = computed(() => activeCategory.value === null
  ? items.value
  : items.value.filter(item => item.categoryId === activeCategory.value))
const shopStatus = computed(() => isOpen.value === null ? '营业状态待更新' : isOpen.value ? '营业中' : '已打烊')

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
    missingImages.value.clear()
    if (!categories.value.some(category => category.id === activeCategory.value)) activeCategory.value = null
  } catch {
    loadError.value = true
  } finally {
    busy.value = false
  }
}

async function openItem(item: MenuItem) {
  selectedItem.value = item
  selectedOptions.value = item.flavors.map(() => '')
  selectedDrinks.value = Array(item.drinkCount).fill('')
  await nextTick()
  dishDialog.value?.showModal()
}

function addFromMenu(item: MenuItem) {
  if (item.flavors.length || item.drinks.length) {
    void openItem(item)
    return
  }
  addItem(item)
}

async function addSelectedItem() {
  const item = selectedItem.value
  if (!item || missingOption.value) return
  const added = await addItem(item, item.flavors.map((group, index) => ({
    groupId: group.id,
    value: selectedOptions.value[index],
  })), selectedDrinks.value)
  if (added) dishDialog.value?.close()
}

async function checkout() {
  if (!canCheckout.value || cartBusy.value || checkingCheckout.value) return
  checkingCheckout.value = true
  try {
    const open = await fetchShopStatus().catch(() => null)
    cartDialog.value?.close()
    if (open === null) {
      uni.showModal({ title: '营业状态查询失败', content: shopStatusError, showCancel: false })
      return
    }
    isOpen.value = open
    if (!open) {
      showShopClosed()
      return
    }
    uni.navigateTo({ url: '/pages/checkout/index' })
  } finally {
    checkingCheckout.value = false
  }
}

function showOrders() {
  uni.navigateTo({ url: '/pages/orders/index' })
}

function showAddresses() {
  uni.navigateTo({ url: '/pages/address/index' })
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
  uni.showModal({ title: '清空购物袋', content: '将清空当前账号的购物袋。', success: result => {
    if (result.confirm) void clearCart()
  } })
}

function backToMenu() {
  activeCategory.value = null
  window.scrollTo(0, 0)
}

onMounted(load)
</script>

<template>
  <div class="customer-h5">
    <div class="topline">
      <header class="shell header">
        <component :is="nativeButton" type="button" class="brand" @click="backToMenu">
          <span class="mark" aria-hidden="true"><span class="bowl"></span></span>ease2k-Takeout
        </component>
        <nav class="customer-actions" aria-label="顾客账号">
          <component :is="nativeButton" type="button" class="quiet" @click="showAddresses">地址簿</component>
          <component :is="nativeButton" type="button" class="quiet" @click="showOrders">我的订单</component>
          <component v-if="customerSession?.kind === 'paired' || returningToGuest" :is="nativeButton" type="button" class="quiet" :disabled="cartBusy || returningToGuest" @click="returnToGuest">{{ returningToGuest ? '正在退出…' : '返回访客' }}</component>
          <component v-else :is="nativeButton" type="button" class="quiet" @click="openMiniProgramLink">同步小程序</component>
        </nav>
      </header>
    </div>
    <main class="shell">
      <section class="hero" aria-labelledby="hero-title">
        <img class="hero-photo" :src="kitchen" alt="" fetchpriority="high">
        <div class="hero-copy">
          <span class="status" :class="{ 'status-muted': !isOpen }" role="status">{{ shopStatus }}</span>
          <h1 id="hero-title"><span>今天吃点</span><span>热乎的</span></h1>
          <p v-if="isOpen">在售菜品与套餐</p>
        </div>
      </section>
      <slot />
      <div v-if="isOpen === false" class="menu-message">
        <p role="status">已打烊</p>
        <component :is="nativeButton" type="button" class="quiet" :disabled="busy" @click="load">刷新营业状态</component>
      </div>
      <div v-else-if="isOpen === null" class="menu-message">
        <p v-if="busy" role="status">正在查询营业状态…</p>
        <template v-else>
          <p role="alert">{{ shopStatusError }}</p>
          <component :is="nativeButton" type="button" class="quiet" @click="load">重新加载</component>
        </template>
      </div>
      <div v-else class="ordering-layout">
        <section class="menu" aria-labelledby="menu-heading">
          <div class="section-heading"><h2 id="menu-heading">菜单</h2></div>
          <div v-if="categories.length" class="tabs" aria-label="菜品分类" role="group">
            <component :is="nativeButton" type="button" class="tab" :aria-pressed="activeCategory === null" @click="activeCategory = null">全部</component>
            <component
              :is="nativeButton"
              v-for="category in categories"
              :key="category.id"
              type="button"
              class="tab"
              :aria-pressed="activeCategory === category.id"
              @click="activeCategory = category.id"
            >{{ category.name }}</component>
          </div>
          <div v-if="loadError" class="menu-message" role="alert">
            <p>菜单加载失败。</p>
            <component :is="nativeButton" type="button" class="quiet" @click="load">重新加载</component>
          </div>
          <p v-else-if="busy" class="menu-message" role="status">正在加载菜单…</p>
          <p v-else-if="!filteredMenu.length" class="menu-message">当前分类暂无在售商品。</p>
          <div v-else class="menulist">
            <article v-for="item in filteredMenu" :key="item.key" class="dish">
              <img
                v-if="item.image && !missingImages.has(item.key)"
                class="dish-photo"
                :src="item.image"
                alt=""
                loading="lazy"
                @error="missingImages.add(item.key)"
              >
              <div v-else class="dish-photo dish-placeholder" aria-hidden="true">暂无图片</div>
              <div class="dish-info">
                <div>
                  <h3 class="dish-name">
                    <component :is="nativeButton" type="button" :aria-label="'查看详情：' + item.name" @click="openItem(item)">{{ item.name }}</component>
                  </h3>
                  <p v-if="item.description" class="dish-desc">{{ item.description }}</p>
                  <p v-if="item.salesLast30Days > 0" class="dish-sales">近 30 天售出 <strong>{{ item.salesLast30Days }}</strong> 份</p>
                </div>
                <strong class="price"><span class="unit">¥</span>{{ formatPrice(item.unitPrice) }}</strong>
              </div>
              <!-- 直接加购可连续点击，刷新期间等待购物袋就绪。 -->
              <component
                :is="nativeButton"
                type="button"
                class="details"
                :disabled="refreshingCart"
                :class="{ 'add-icon': !item.flavors.length && !item.drinks.length }"
                :aria-label="(item.drinks.length ? '选饮品：' : item.flavors.length ? '选口味：' : '加入购物袋：') + item.name"
                @click="addFromMenu(item)"
              >{{ item.drinks.length ? '选饮品' : item.flavors.length ? '选口味' : '+' }}</component>
            </article>
          </div>
        </section>
        <aside class="desktop-bag" aria-label="购物袋">
          <div class="bag-heading"><h2>购物袋</h2><span>{{ cartCount }} 件</span></div>
          <CartLines v-if="cartCount" :lines="cart" editable />
          <p v-else class="bag-empty">选几道菜，加入购物袋。</p>
          <p v-if="customerSession && guestCart.length" class="order-note">有本机选品，可在结算时导入。</p>
          <p v-if="cartError" class="order-error" role="alert">{{ cartError }} <component :is="nativeButton" type="button" class="quiet" @click="reloadCart(true)">刷新购物袋</component></p>
          <div class="bag-total" aria-live="polite"><span>菜品小计</span><strong class="price">¥{{ formatPrice(cartSubtotal) }}</strong></div>
          <component :is="nativeButton" type="button" class="primary" :disabled="!canCheckout || cartBusy || checkingCheckout" @click="checkout">去结算</component>
          <component v-if="customerSession && cartCount" :is="nativeButton" type="button" class="quiet" :disabled="cartBusy" @click="confirmClearCart">清空购物袋</component>
        </aside>
      </div>
    </main>
    <div v-if="isOpen" class="mobile-bag">
      <div class="shell mobile-bag-inner">
        <component :is="nativeButton" type="button" class="cart-toggle" aria-label="查看购物袋" @click="cartDialog?.showModal()">
          <span class="bag-icon" aria-hidden="true"></span>
          <span class="mobile-bag-info" aria-live="polite">
            <strong class="price">¥{{ formatPrice(cartSubtotal) }}</strong>
            <small>{{ cartCount ? '购物袋 · ' + cartCount + ' 件' : '购物袋为空' }}</small>
          </span>
        </component>
        <component :is="nativeButton" type="button" class="primary" :disabled="!canCheckout || cartBusy || checkingCheckout" @click="checkout">去结算</component>
      </div>
    </div>
    <dialog ref="dishDialog" aria-labelledby="dish-name" @click.self="dishDialog?.close()" @close="selectedItem = null">
      <template v-if="selectedItem">
        <div class="dialog-head">
          <h2 id="dish-name">{{ selectedItem.name }}</h2>
          <component :is="nativeButton" type="button" class="close" aria-label="关闭" @click="dishDialog?.close()">×</component>
        </div>
        <img
          v-if="selectedItem.image && !missingImages.has(selectedItem.key)"
          class="detail-photo"
          :src="selectedItem.image"
          :alt="selectedItem.name"
          @error="missingImages.add(selectedItem.key)"
        >
        <p v-if="selectedItem.description" class="detail-desc">{{ selectedItem.description }}</p>
        <fieldset v-for="(group, index) in selectedItem.flavors" :key="group.id" class="flavor-field">
          <legend>{{ group.name }}</legend>
          <div class="flavor-options">
            <component :is="'label'" v-for="option in group.options" :key="option" :class="{ 'is-selected': selectedOptions[index] === option }">
              <component :is="'input'" type="radio" :name="'flavor-' + group.id" :value="option" :checked="selectedOptions[index] === option" @change="selectedOptions[index] = option" />
              {{ option }}
            </component>
          </div>
        </fieldset>
        <fieldset v-for="(_, index) in selectedDrinks" :key="'drink-' + index" class="flavor-field">
          <legend>{{ selectedDrinks.length === 1 ? '套餐饮品' : '第 ' + (index + 1) + ' 杯饮品' }}</legend>
          <div class="flavor-options">
            <component :is="'label'" v-for="drink in selectedItem.drinks" :key="drink.name" :class="{ 'is-selected': selectedDrinks[index] === drink.name }">
              <component :is="'input'" type="radio" :name="'drink-' + index" :value="drink.name" :checked="selectedDrinks[index] === drink.name" @change="selectedDrinks[index] = drink.name" />
              {{ drink.name }}{{ drink.extraCents ? ` +¥${formatPrice(drink.extraCents)}` : '' }}
            </component>
          </div>
        </fieldset>
        <p v-if="cartError" class="order-error" role="alert">{{ cartError }}</p>
        <div class="detail-action">
          <strong class="price detail-price"><span class="unit">¥</span>{{ formatPrice(detailPrice) }}</strong>
          <component :is="nativeButton" type="button" class="primary" :disabled="missingOption || cartBusy" @click="addSelectedItem">加入购物袋</component>
        </div>
      </template>
    </dialog>
    <dialog ref="cartDialog" aria-labelledby="cart-title" @click.self="cartDialog?.close()">
      <div class="dialog-head">
        <h2 id="cart-title">购物袋</h2>
        <component :is="nativeButton" type="button" class="close" aria-label="关闭" @click="cartDialog?.close()">×</component>
      </div>
      <CartLines v-if="cartCount" :lines="cart" editable />
      <p v-else class="bag-empty">选几道菜，加入购物袋。</p>
      <p v-if="customerSession && guestCart.length" class="order-note">有本机选品，可在结算时导入。</p>
      <p v-if="cartError" class="order-error" role="alert">{{ cartError }} <component :is="nativeButton" type="button" class="quiet" @click="reloadCart(true)">刷新购物袋</component></p>
      <div class="bag-total" aria-live="polite"><span>菜品小计</span><strong class="price">¥{{ formatPrice(cartSubtotal) }}</strong></div>
      <component :is="nativeButton" type="button" class="primary" :disabled="!canCheckout || cartBusy || checkingCheckout" @click="checkout">去结算</component>
      <component v-if="customerSession && cartCount" :is="nativeButton" type="button" class="quiet" :disabled="cartBusy" @click="confirmClearCart">清空购物袋</component>
    </dialog>
  </div>
</template>
