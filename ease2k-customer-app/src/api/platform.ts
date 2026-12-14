declare const API_BASE_URL: string
export const wechat = process.env.TARO_ENV === 'weapp'

// H5 走同源代理，小程序只能访问构建时配置的 HTTPS 服务。
export function endpoint(path: string) {
  if (!wechat) return path
  const base = API_BASE_URL.trim().replace(/\/+$/, '')
  // 本地开发者工具可连接同机后端，正式构建要求 HTTPS。
  if (process.env.NODE_ENV === 'development' && !base) return 'http://127.0.0.1:8080' + path
  if (!/^https:\/\/[^/]+/.test(base)) throw new Error('请配置小程序 HTTPS 服务地址')
  return base + path
}
