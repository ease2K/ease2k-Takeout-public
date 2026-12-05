<script setup lang="ts">
import DeliveryPanel from '../../components/DeliveryPanel.vue'

// #ifdef H5
import { onShow } from '@dcloudio/uni-app'
import CustomerMenu from '../../components/h5/CustomerMenu.vue'
import { reloadCart } from '../../components/h5/order-state'

onShow(() => { void reloadCart(true) })
// #endif
</script>

<template>
  <!-- #ifdef H5 -->
  <CustomerMenu>
    <DeliveryPanel embedded />
  </CustomerMenu>
  <!-- #endif -->

  <!-- #ifndef H5 -->
  <DeliveryPanel />
  <!-- #endif -->
</template>
