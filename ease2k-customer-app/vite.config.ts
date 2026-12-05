import uni from '@dcloudio/vite-plugin-uni'
import { defineConfig } from 'vite'

export default defineConfig(({ command }) => ({
  base: command === 'build' ? '/h5/' : '/',
  plugins: [uni()],
  server: {
    host: '127.0.0.1',
    port: 5174,
    strictPort: true,
    proxy: {
        '/user/user/h5/guest': {
          target: 'http://127.0.0.1:8080',
          configure(proxy) {
            proxy.on('proxyRes', (response, request) => {
              if (request.socket.remoteAddress !== '127.0.0.1') return
              const cookies: string[] | undefined = response.headers['set-cookie']
              if (cookies) response.headers['set-cookie'] = cookies.map(cookie => {
                return cookie.startsWith('ease2k_h5_guest=') ? cookie.replace(/;\s*Secure(?=;|$)/i, '') : cookie
              })
            })
          },
        },
      '/user/': 'http://127.0.0.1:8080',
    },
  },
}))
