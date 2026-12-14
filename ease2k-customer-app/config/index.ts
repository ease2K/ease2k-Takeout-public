import { defineConfig } from '@tarojs/cli'

// 两个目标分别输出，避免连续构建时覆盖另一端的产物。
const web = process.env.TARO_ENV === 'h5'
const production = process.env.NODE_ENV === 'production'
export default defineConfig({
  projectName: 'ease2k-takeout',
  date: '2026-12-14',
  designWidth: 750,
  deviceRatio: { 750: 1 },
  framework: 'react',
  compiler: 'vite',
  sourceRoot: 'src',
  outputRoot: web ? 'dist/build/h5' : 'dist/build/mp-weixin',
  defineConstants: {
    // 门店联系电话可选，未设置时隐藏拨号入口。
    STORE_PHONE: JSON.stringify(process.env.TARO_APP_STORE_PHONE || ''),
    API_BASE_URL: JSON.stringify(web ? '' : process.env.TARO_APP_API_BASE_URL || ''),
  },
  mini: { postcss: { pxtransform: { enable: false } } },
  h5: {
    publicPath: production ? '/h5/' : '/',
    router: { mode: 'hash' },
    postcss: { pxtransform: { enable: false } },
    devServer: {
      host: '127.0.0.1',
      port: 5174,
      proxy: {
        '/user/': {
          target: 'http://127.0.0.1:8080',
          // 仅本机 HTTP 开发时允许访客 Cookie 回传。
          configure(proxy) {
            proxy.on('proxyRes', (response, request) => {
              if (request.socket.remoteAddress !== '127.0.0.1') return
              const cookies = response.headers['set-cookie']
              if (cookies)
                response.headers['set-cookie'] = cookies.map((cookie) =>
                  cookie.startsWith('ease2k_h5_guest=') ? cookie.replace(/;\s*Secure(?=;|$)/i, '') : cookie,
                )
            })
          },
        },
      },
    },
  },
})
