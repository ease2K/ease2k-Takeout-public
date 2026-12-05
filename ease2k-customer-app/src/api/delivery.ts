interface DeliverySettings {
  storeAddress: string
}

interface ApiResult {
  code: number
  msg?: string
  data: DeliverySettings | null
}

export function getDeliverySettings(): Promise<DeliverySettings> {
  const baseUrl = (import.meta.env.VITE_API_BASE_URL ?? '').trim().replace(/\/+$/, '')
  // #ifdef MP-WEIXIN
  if (!baseUrl.startsWith('https://')) {
    return Promise.reject(new Error('小程序尚未配置 HTTPS 服务地址'))
  }
  // #endif

  return new Promise((resolve, reject) => {
    uni.request({
      url: `${baseUrl}/user/shop/delivery`,
      method: 'GET',
      timeout: 25000,
      header: { 'Content-Type': 'application/json' },
      success({ data, statusCode }) {
        const result = typeof data === 'object' && data ? data as ApiResult : null
        if (statusCode !== 200 || result?.code !== 1 || result.data == null) {
          reject(new Error(result?.msg || '暂时无法获取门店信息，请稍后重试'))
          return
        }
        resolve(result.data)
      },
      fail() {
        reject(new Error('无法获取门店信息，请检查网络后重试'))
      },
    })
  })
}
