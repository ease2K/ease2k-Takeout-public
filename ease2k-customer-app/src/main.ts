import { createSSRApp } from 'vue'
import App from './App.vue'

// #ifdef H5
import './styles/customer-h5.css'
// #endif

export function createApp() {
  return { app: createSSRApp(App) }
}
