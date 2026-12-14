import Taro from '@tarojs/taro'
import { endpoint } from './platform'

// 门店地址与菜单使用同一个服务地址。
export async function getDeliverySettings() {
  const { data, statusCode } = await Taro.request<{ code: number; data: { storeAddress: string } }>({
    url: endpoint('/user/shop/delivery'), timeout: 25000,
  })
  if (statusCode !== 200 || data?.code !== 1 || !data.data) throw new Error('暂时无法获取门店信息')
  return data.data
}
