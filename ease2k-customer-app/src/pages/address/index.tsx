import Taro, { useLoad, useDidShow } from '@tarojs/taro'
import { View, Button, Text, Input, Textarea } from '@tarojs/components'
import { useSignals } from '@preact/signals-react/runtime'
import { useComputed, useSignal } from '@preact/signals-react'
import {
  addressLabels,
  addressText,
  errorMessage,
  getAddress,
  listAddresses,
  removeAddress,
  saveAddress,
  setDefaultAddress,
} from '../../api/customer'
import type { Address, AddressInput } from '../../api/customer'
import { checkoutAddressId, goBack } from '../../components/checkout-data'
import { provinces } from '../../components/regions'
import Choice from '../../components/Choice'
import { useCustomerChange } from '../../api/useCustomerChange'

// 选择地址时返回结算页，普通入口可管理地址簿。
export default function AddressPage() {
  useSignals()

  const selectMode = useSignal(false)
  const addresses = useSignal<Address[]>([])
  const loading = useSignal(false)
  const processing = useSignal(false)
  const editing = useSignal(false)
  const editId = useSignal<number>()
  const error = useSignal('')
  const form = useSignal<AddressInput>({
    consignee: '',
    sex: '0',
    phone: '',
    label: '2',
    detail: '',
    provinceCode: '',
    provinceName: '',
    cityCode: '',
    cityName: '',
    districtCode: '',
    districtName: '',
  })

  const cities = useComputed(
    () => provinces.find((province) => province[0] === form.value.provinceCode)?.[2] ?? [],
  )
  const districts = useComputed(() => cities.value.find((city) => city[0] === form.value.cityCode)?.[2] ?? [])

  useLoad((query) => {
    selectMode.value = query?.select === '1'
  })
  useDidShow(() => {
    void load()
  })
  useCustomerChange(() => {
    addresses.value = []
    editing.value = false
  })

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
      form.value = {
        consignee: '',
        sex: '0',
        phone: '',
        label: '2',
        detail: '',
        provinceCode: '',
        provinceName: '',
        cityCode: '',
        cityName: '',
        districtCode: '',
        districtName: '',
      }
      editId.value = undefined
      editing.value = true
      return
    }
    processing.value = true
    try {
      const saved = await getAddress(address.id)
      form.value = {
        consignee: saved.consignee,
        sex: String(saved.sex ?? '0'),
        phone: saved.phone,
        label: String(saved.label ?? ''),
        detail: saved.detail,
        provinceCode: saved.provinceCode || '',
        provinceName: saved.provinceName || '',
        cityCode: saved.cityCode || '',
        cityName: saved.cityName || '',
        districtCode: saved.districtCode || '',
        districtName: saved.districtName || '',
      }
      editId.value = saved.id
      editing.value = true
    } catch (reason) {
      error.value = errorMessage(reason)
    } finally {
      processing.value = false
    }
  }

  function changeProvince(code: string) {
    const province = provinces.find((option) => option[0] === code)
    form.value = { ...form.value, provinceCode: province?.[0] ?? '', provinceName: province?.[1] ?? '' }
    changeCity('')
  }

  function changeCity(code: string) {
    const city = cities.value.find((option) => option[0] === code)
    form.value = { ...form.value, cityCode: city?.[0] ?? '', cityName: city?.[1] ?? '' }
    changeDistrict('')
  }

  function changeDistrict(code: string) {
    const district = districts.value.find((option) => option[0] === code)
    form.value = { ...form.value, districtCode: district?.[0] ?? '', districtName: district?.[1] ?? '' }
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

  // 微信和 H5 统一从按钮触发校验，避免表单事件差异。
  function save() {
    const consignee = form.value.consignee.trim()
    const phone = form.value.phone.trim()
    const detail = form.value.detail.trim()
    if (consignee.length < 2 || consignee.length > 12) error.value = '请输入 2–12 个字的联系人姓名。'
    else if (!/^1[3-9]\d{9}$/.test(phone)) error.value = '请输入有效的 11 位手机号。'
    else if (!form.value.provinceCode || !form.value.cityCode || !form.value.districtCode)
      error.value = '请选择省、市、区。'
    else if (!detail) error.value = '请填写楼栋、门牌号等详细地址。'
    else void mutate(() => saveAddress({ ...form.value, consignee, phone, detail }, editId.value), true)
  }

  function confirmRemove(id: number) {
    Taro.showModal({
      title: '删除地址',
      content: '确定删除这个收货地址？',
      success: (result) => {
        if (result.confirm)
          void mutate(async () => {
            await removeAddress(id)
            if (checkoutAddressId.value === id) checkoutAddressId.value = null
          })
      },
    })
  }

  return (
    <View className="shell order-page ui-main">
      <View className="order-header">
        <Button
          className="quiet control"
          disabled={processing.value}
          onClick={() => {
            editing.value ? ((editing.value = false), (error.value = '')) : goBack()
          }}
        >
          返回
        </Button>
        <View className="ui-h1">
          {editing.value
            ? editId.value
              ? '修改收货地址'
              : '新增收货地址'
            : selectMode.value
              ? '选择收货地址'
              : '地址簿'}
        </View>
      </View>
      {editing.value ? (
        <View className="order-panel address-panel">
          <View className="address-fields">
            <View className="order-field">
              <Text>联系人</Text>
              <Input
                className="order-input"
                maxlength={12}
                value={form.value.consignee}
                onInput={(event) => {
                  form.value = { ...form.value, consignee: event.detail.value }
                }}
              ></Input>
            </View>
            <View className="order-field">
              <Text>称呼</Text>
              <Choice
                value={String(form.value.sex)}
                options={[
                  ['0', '先生'],
                  ['1', '女士'],
                ]}
                onChange={(value) => {
                  form.value = { ...form.value, sex: value }
                }}
              />
            </View>
            <View className="order-field">
              <Text>手机号</Text>
              <Input
                className="order-input"
                maxlength={11}
                type="number"
                value={form.value.phone}
                onInput={(event) => {
                  form.value = { ...form.value, phone: event.detail.value }
                }}
              ></Input>
            </View>
            <View className="order-field">
              <Text>地址标签</Text>
              <Choice
                value={String(form.value.label)}
                options={Object.entries(addressLabels)}
                onChange={(value) => {
                  form.value = { ...form.value, label: value }
                }}
                fallback={form.value.label}
              />
            </View>
          </View>
          <View className="region-fields">
            <View className="order-field">
              <Text>省</Text>
              <Choice
                value={String(form.value.provinceCode)}
                options={provinces}
                onChange={(value) => {
                  changeProvince(value)
                }}
                fallback={form.value.provinceName}
              />
            </View>
            <View className="order-field">
              <Text>市</Text>
              <Choice
                disabled={!form.value.provinceCode}
                value={String(form.value.cityCode)}
                options={cities.value}
                onChange={(value) => {
                  changeCity(value)
                }}
                fallback={form.value.cityName}
              />
            </View>
            <View className="order-field">
              <Text>区 / 县</Text>
              <Choice
                disabled={!form.value.cityCode}
                value={String(form.value.districtCode)}
                options={districts.value}
                onChange={(value) => {
                  changeDistrict(value)
                }}
                fallback={form.value.districtName}
              />
            </View>
          </View>
          <View className="order-field">
            <Text>详细地址</Text>
            <Textarea
              className="order-input order-remark"
              placeholder="小区、楼栋和门牌号"
              maxlength={120}
              value={form.value.detail}
              onInput={(event) => {
                form.value = { ...form.value, detail: event.detail.value }
              }}
            ></Textarea>
          </View>
          {error.value ? (
            <View className="order-error ui-p" role="alert">
              {error.value}
            </View>
          ) : null}
          <Button className="primary control" onClick={save} disabled={processing.value}>
            {processing.value ? '正在保存…' : '保存地址'}
          </Button>
        </View>
      ) : (
        <View className="address-panel">
          {loading.value ? (
            <View className="order-note ui-p" role="status">
              正在读取地址簿…
            </View>
          ) : null}
          {error.value ? (
            <View className="order-error" role="alert">
              {error.value}{' '}
              <Button className="quiet control" onClick={() => load()}>
                刷新地址簿
              </Button>
            </View>
          ) : null}
          {!loading.value && !error.value && !addresses.value.length ? (
            <View className="order-empty ui-p">还没有收货地址。</View>
          ) : null}
          {addresses.value.map((address) => (
            <View className="order-panel address-card" key={address.id}>
              <View className="ui-p">
                <Text className="ui-strong">
                  {address.consignee} {address.sex === '1' ? '女士' : '先生'}
                </Text>{' '}
                <Text className="phone">{address.phone}</Text>
              </View>
              <View className="ui-p">{addressText(address)}</View>
              <View className="address-meta">
                {address.label ? (
                  <Text className="address-tag">{addressLabels[address.label] || address.label}</Text>
                ) : null}
                {address.isDefault === 1 ? <Text className="address-tag">默认地址</Text> : null}
              </View>
              <View className="order-actions">
                {selectMode.value ? (
                  <Button className="primary control" disabled={processing.value} onClick={() => choose(address)}>
                    使用此地址
                  </Button>
                ) : null}
                {address.isDefault !== 1 ? (
                  <Button
                    className="quiet control"
                    disabled={processing.value}
                    onClick={() => {
                      mutate(() => setDefaultAddress(address.id))
                    }}
                  >
                    设为默认
                  </Button>
                ) : null}
                <Button className="quiet control" disabled={processing.value} onClick={() => edit(address)}>
                  编辑
                </Button>
                <Button
                  className="quiet control"
                  disabled={processing.value}
                  onClick={() => confirmRemove(address.id)}
                >
                  删除
                </Button>
              </View>
            </View>
          ))}
          <Button className="primary control" disabled={loading.value || processing.value} onClick={() => edit()}>
            新增地址
          </Button>
        </View>
      )}
    </View>
  )
}
