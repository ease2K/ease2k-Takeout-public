<script setup lang="ts">
import { formatPrice } from './menu'
// 加减操作由购物袋队列串行执行。
import { adjustQuantity, refreshingCart } from './order-state'
import type { CartLine } from './order-state'

defineProps<{ lines: CartLine[]; editable?: boolean }>()
const nativeButton = 'button'
</script>

<template>
  <ul class="cart-lines" aria-label="已选菜品">
    <li v-for="line in lines" :key="line.key" class="cart-line">
      <div>
        <strong>{{ line.name }}</strong>
        <p v-if="line.displayFlavor || line.drink || line.options.length" class="cart-options">{{ line.displayFlavor || line.drink || line.options.map(option => option.value).join('、') }}</p>
        <span class="cart-unit">¥{{ formatPrice(line.unitPrice) }}</span>
      </div>
      <div v-if="editable" class="quantity">
        <component :is="nativeButton" type="button" :disabled="refreshingCart" :aria-label="'减少' + line.name" @click="adjustQuantity(line.key, -1)">−</component>
        <span :aria-label="'数量 ' + line.quantity">{{ line.quantity }}</span>
        <component :is="nativeButton" type="button" :disabled="refreshingCart" :aria-label="'增加' + line.name" @click="adjustQuantity(line.key, 1)">+</component>
      </div>
      <span v-else class="cart-unit">× {{ line.quantity }}</span>
    </li>
  </ul>
</template>
