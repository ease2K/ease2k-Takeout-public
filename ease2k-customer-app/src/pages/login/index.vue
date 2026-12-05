<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { CustomerApiError, errorMessage, redeemPairing, setCustomerSession, startPairing } from '../../api/customer'
import { goBack } from '../../components/h5/checkout-data'

const nativeButton = 'button'
const code = ref('')
const creating = ref(false)
const waiting = ref(false)
const error = ref('')
let timer: ReturnType<typeof setTimeout> | undefined
let revision = 0

async function createCode() {
  const currentRevision = ++revision
  clearTimeout(timer)
  creating.value = true
  waiting.value = false
  code.value = ''
  error.value = ''
  try {
    const challenge = await startPairing()
    if (currentRevision !== revision) return
    code.value = challenge.code
    waiting.value = true
    const expiresAt = Date.now() + challenge.expiresIn * 1000

    async function poll() {
      if (currentRevision !== revision) return
      if (Date.now() >= expiresAt) {
        waiting.value = false
        error.value = '配对码已过期，请重新生成。'
        return
      }
      try {
        const session = await redeemPairing(challenge.code, challenge.proof)
        if (currentRevision !== revision) return
        error.value = ''
        if (session) {
          waiting.value = false
          setCustomerSession(session)
          goBack()
          return
        }
      } catch (reason) {
        if (currentRevision !== revision) return
        error.value = errorMessage(reason)
        if (reason instanceof CustomerApiError) {
          waiting.value = false
          return
        }
      }
      timer = setTimeout(poll, 2500)
    }

    timer = setTimeout(poll, 1500)
  } catch (reason) {
    if (currentRevision === revision) error.value = errorMessage(reason)
  } finally {
    if (currentRevision === revision) creating.value = false
  }
}

onMounted(createCode)
onUnmounted(() => { revision++; clearTimeout(timer) })
</script>

<template>
  <main class="shell order-page">
    <div class="order-header">
      <component :is="nativeButton" type="button" class="quiet" @click="goBack()">返回</component>
      <h1>同步小程序账号</h1>
    </div>
    <section class="order-panel pair-panel">
      <p>打开小程序，在「我的 → 登录网页版」中输入以下配对码。</p>
      <p v-if="code" class="pair-code" aria-label="配对码">{{ code }}</p>
      <p v-if="waiting" class="order-note" role="status">等待小程序确认，配对码 5 分钟有效。</p>
      <p v-if="error" class="order-error" role="alert">{{ error }}</p>
      <component :is="nativeButton" type="button" class="quiet" :disabled="creating" @click="createCode">
        {{ creating ? '正在生成…' : '重新生成配对码' }}
      </component>
    </section>
  </main>
</template>
