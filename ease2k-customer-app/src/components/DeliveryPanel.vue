<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getDeliverySettings } from '../api/delivery'

defineProps<{ embedded?: boolean }>()

const storeAddress = ref<string | null>(null)
const settingsError = ref(false)

async function loadSettings() {
  settingsError.value = false
  try {
    const settings = await getDeliverySettings()
    storeAddress.value = settings.storeAddress
  } catch {
    settingsError.value = true
  }
}

onMounted(loadSettings)
</script>

<template>
  <view class="delivery-page" :class="{ 'delivery-page-embedded': embedded }">
    <view class="delivery-shell">
      <view class="store-line">
        <text class="store-label">门店地址</text>
        <text v-if="storeAddress !== null" class="store-address">{{ storeAddress }}</text>
        <button v-else-if="settingsError" class="store-retry" @click="loadSettings">重新获取门店信息</button>
        <text v-else class="store-address">正在读取门店信息</text>
      </view>
    </view>
  </view>
</template>

<style scoped>
.delivery-page {
  --ink: #23201d;
  --accent: #b73720;
  --line: #ede5dc;
  --muted: #625951;
  min-height: 100vh;
  background: #f8f5f0;
  color: var(--ink);
  font-family: "Avenir Next", "PingFang SC", "Microsoft YaHei", system-ui, sans-serif;
}

.delivery-shell {
  max-width: 1000px;
  margin: 0 auto;
  padding: 42px 28px 56px;
}

.store-line {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 6px 14px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--line);
  font-size: 14px;
  line-height: 1.55;
}

.store-label { color: var(--accent); font-weight: 600; }
.store-address { color: var(--muted); }

.store-retry {
  margin: 0;
  padding: 0;
  background: transparent;
  color: var(--accent);
  font-size: 14px;
  line-height: 1.55;
  text-decoration: underline;
}

.store-retry::after { border: 0; }

.store-retry:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 3px;
}

.delivery-page-embedded {
  min-height: 0;
  margin-bottom: 28px;
  background: transparent;
  font-family: inherit;
}

.delivery-page-embedded .delivery-shell {
  max-width: none;
  padding: 0;
}

.delivery-page-embedded .store-line { padding-bottom: 11px; }
.delivery-page-embedded .store-retry { border-radius: 0; }

@media (max-width: 620px) {
  .delivery-shell { padding: 24px 20px 40px; }
}
</style>
