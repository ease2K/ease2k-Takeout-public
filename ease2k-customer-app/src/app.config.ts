// 顾客端两个构建目标共享点餐、更新日志、地址、订单和配对入口。
export default defineAppConfig({
  pages: [
    'pages/index/index',
    'pages/changes/index',
    'pages/address/index',
    'pages/checkout/index',
    'pages/orders/index',
    'pages/orders/detail',
    'pages/login/index',
  ],
  window: {
    navigationBarTitleText: 'ease2k-Takeout',
    navigationBarBackgroundColor: '#f8f5f0',
    backgroundColor: '#f8f5f0',
  },
})
