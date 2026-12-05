<script setup lang="ts">
import { onLoad, onShow } from '@dcloudio/uni-app'
import { computed, reactive, ref, watch } from 'vue'
import { addressLabels, addressText, customerSession, errorMessage, getAddress, listAddresses, removeAddress, saveAddress, setDefaultAddress } from '../../api/customer'
import type { Address, AddressInput } from '../../api/customer'
import { checkoutAddressId, goBack } from '../../components/h5/checkout-data'
import { provinces } from '../../components/h5/regions'
const nativeButton = 'button'

const selectMode = ref(false)
const addresses = ref<Address[]>([])
const loading = ref(false)
const processing = ref(false)
const editing = ref(false)
const editId = ref<number>()
const error = ref('')
const form = reactive<AddressInput>({
  consignee: '', sex: '0', phone: '', label: '2', detail: '',
  provinceCode: '', provinceName: '', cityCode: '', cityName: '', districtCode: '', districtName: '',
})

const cities = computed(() => provinces.find(province => province[0] === form.provinceCode)?.[2] ?? [])
const districts = computed(() => cities.value.find(city => city[0] === form.cityCode)?.[2] ?? [])

onLoad(query => { selectMode.value = query?.select === '1' })
onShow(() => { void load() })
watch(() => customerSession.value?.id, () => {
  addresses.value = []
  editing.value = false
}, { flush: 'sync' })

async function load() {
  if (loading.value) return
  error.value = ''
  loading.value = true
  try {
    const list = await listAddresses()
    addresses.value = [...list].sort((a, b) => b.isDefault - a.isDefault)
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    loading.value = false
  }
}

async function edit(address?: Address) {
  if (processing.value) return
  error.value = ''
  if (address === undefined) {
    Object.assign(form, {
      consignee: '', sex: '0', phone: '', label: '2', detail: '',
      provinceCode: '', provinceName: '', cityCode: '', cityName: '', districtCode: '', districtName: '',
    })
    editId.value = undefined
    editing.value = true
    return
  }
  processing.value = true
  try {
    const saved = await getAddress(address.id)
    Object.assign(form, {
      consignee: saved.consignee, sex: String(saved.sex ?? '0'), phone: saved.phone,
      label: String(saved.label ?? ''), detail: saved.detail,
      provinceCode: saved.provinceCode || '', provinceName: saved.provinceName || '', cityCode: saved.cityCode || '',
      cityName: saved.cityName || '', districtCode: saved.districtCode || '', districtName: saved.districtName || '',
    })
    editId.value = saved.id
    editing.value = true
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    processing.value = false
  }
}

function changeProvince(code: string) {
  const province = provinces.find(option => option[0] === code)
  form.provinceCode = province?.[0] ?? ''
  form.provinceName = province?.[1] ?? ''
  changeCity('')
}

function changeCity(code: string) {
  const city = cities.value.find(option => option[0] === code)
  form.cityCode = city?.[0] ?? ''
  form.cityName = city?.[1] ?? ''
  changeDistrict('')
}

function changeDistrict(code: string) {
  const district = districts.value.find(option => option[0] === code)
  form.districtCode = district?.[0] ?? ''
  form.districtName = district?.[1] ?? ''
}

function choose(address: Address) {
  checkoutAddressId.value = address.id
  goBack('/pages/checkout/index')
}

async function mutate(operation: () => Promise<void>, closeEditor = false) {
  if (processing.value) return
  processing.value = true
  error.value = ''
  try {
    await operation()
    if (closeEditor) editing.value = false
    await load()
  } catch (reason) {
    error.value = errorMessage(reason)
  } finally {
    processing.value = false
  }
}

function save() {
  const consignee = form.consignee.trim()
  const phone = form.phone.trim()
  const detail = form.detail.trim()
  if (consignee.length < 2 || consignee.length > 12) error.value = '请输入 2–12 个字的联系人姓名。'
  else if (!/^1[3-9]\d{9}$/.test(phone)) error.value = '请输入有效的 11 位手机号。'
  else if (!form.provinceCode || !form.cityCode || !form.districtCode) error.value = '请选择省、市、区。'
  else if (!detail) error.value = '请填写楼栋、门牌号等详细地址。'
  else void mutate(() => saveAddress({ ...form, consignee, phone, detail }, editId.value), true)
}

function confirmRemove(id: number) {
  uni.showModal({ title: '删除地址', content: '确定删除这个收货地址？', success: result => {
    if (result.confirm) void mutate(async () => {
      await removeAddress(id)
      if (checkoutAddressId.value === id) checkoutAddressId.value = null
    })
  } })
}
</script>

<template>
  <main class="shell order-page">
    <div class="order-header">
      <component :is="nativeButton" type="button" class="quiet" :disabled="processing" @click="editing ? (editing = false, error = '') : goBack()">返回</component>
      <h1>{{ editing ? (editId ? '修改收货地址' : '新增收货地址') : selectMode ? '选择收货地址' : '地址簿' }}</h1>
    </div>
    <component v-if="editing" :is="'form'" class="order-panel address-panel" @submit.prevent="save">
      <div class="address-fields">
        <component :is="'label'" class="order-field"><span>联系人</span>
          <component :is="'input'" class="order-input" autocomplete="name" required maxlength="12" :value="form.consignee" @input="form.consignee = ($event.target as HTMLInputElement).value" />
        </component>
        <component :is="'label'" class="order-field"><span>称呼</span>
          <component :is="'select'" class="order-input" :value="form.sex" @change="form.sex = ($event.target as HTMLSelectElement).value">
            <option value="0">先生</option><option value="1">女士</option>
          </component>
        </component>
        <component :is="'label'" class="order-field"><span>手机号</span>
          <component :is="'input'" class="order-input" type="tel" autocomplete="tel" required maxlength="11" :value="form.phone" @input="form.phone = ($event.target as HTMLInputElement).value" />
        </component>
        <component :is="'label'" class="order-field"><span>地址标签</span>
          <component :is="'select'" class="order-input" :value="form.label" @change="form.label = ($event.target as HTMLSelectElement).value">
            <option v-if="!addressLabels[form.label]" :value="form.label">{{ form.label || '未设置标签' }}</option>
            <option v-for="(label, key) in addressLabels" :key="key" :value="key">{{ label }}</option>
          </component>
        </component>
      </div>
      <div class="region-fields">
        <component :is="'label'" class="order-field"><span>省</span>
          <component :is="'select'" class="order-input" :value="form.provinceCode" required @change="changeProvince(($event.target as HTMLSelectElement).value)">
            <option value="" disabled>请选择</option>
            <option v-if="form.provinceCode && !provinces.some(region => region[0] === form.provinceCode)" :value="form.provinceCode">{{ form.provinceName }}</option>
            <option v-for="[code, name] in provinces" :key="code" :value="code">{{ name }}</option>
          </component>
        </component>
        <component :is="'label'" class="order-field"><span>市</span>
          <component :is="'select'" class="order-input" :value="form.cityCode" :disabled="!form.provinceCode" required @change="changeCity(($event.target as HTMLSelectElement).value)">
            <option value="" disabled>请选择</option>
            <option v-if="form.cityCode && !cities.some(region => region[0] === form.cityCode)" :value="form.cityCode">{{ form.cityName }}</option>
            <option v-for="[code, name] in cities" :key="code" :value="code">{{ name }}</option>
          </component>
        </component>
        <component :is="'label'" class="order-field"><span>区 / 县</span>
          <component :is="'select'" class="order-input" :value="form.districtCode" :disabled="!form.cityCode" required @change="changeDistrict(($event.target as HTMLSelectElement).value)">
            <option value="" disabled>请选择</option>
            <option v-if="form.districtCode && !districts.some(region => region[0] === form.districtCode)" :value="form.districtCode">{{ form.districtName }}</option>
            <option v-for="[code, name] in districts" :key="code" :value="code">{{ name }}</option>
          </component>
        </component>
      </div>
      <component :is="'label'" class="order-field"><span>详细地址</span>
        <component :is="'textarea'" class="order-input order-remark" required rows="2" maxlength="120" placeholder="小区、楼栋和门牌号" :value="form.detail" @input="form.detail = ($event.target as HTMLTextAreaElement).value" />
      </component>
      <p v-if="error" class="order-error" role="alert">{{ error }}</p>
      <component :is="nativeButton" type="submit" class="primary" :disabled="processing">{{ processing ? '正在保存…' : '保存地址' }}</component>
    </component>
    <section v-else class="address-panel">
      <p v-if="loading" class="order-note" role="status">正在读取地址簿…</p>
      <div v-if="error" class="order-error" role="alert">{{ error }} <component :is="nativeButton" type="button" class="quiet" @click="load">刷新地址簿</component></div>
      <p v-if="!loading && !error && !addresses.length" class="order-empty">还没有收货地址。</p>
      <article v-for="address in addresses" :key="address.id" class="order-panel address-card">
        <p><strong>{{ address.consignee }} {{ address.sex === '1' ? '女士' : '先生' }}</strong> <span>{{ address.phone }}</span></p>
        <p>{{ addressText(address) }}</p>
        <div class="address-meta">
          <span v-if="address.label" class="address-tag">{{ addressLabels[address.label] || address.label }}</span>
          <span v-if="address.isDefault === 1" class="address-tag">默认地址</span>
        </div>
        <div class="order-actions">
          <component v-if="selectMode" :is="nativeButton" type="button" class="primary" :disabled="processing" @click="choose(address)">使用此地址</component>
          <component v-if="address.isDefault !== 1" :is="nativeButton" type="button" class="quiet" :disabled="processing" @click="mutate(() => setDefaultAddress(address.id))">设为默认</component>
          <component :is="nativeButton" type="button" class="quiet" :disabled="processing" @click="edit(address)">编辑</component>
          <component :is="nativeButton" type="button" class="quiet" :disabled="processing" @click="confirmRemove(address.id)">删除</component>
        </div>
      </article>
      <component :is="nativeButton" type="button" class="primary" :disabled="loading || processing" @click="edit()">新增地址</component>
    </section>
  </main>
</template>
