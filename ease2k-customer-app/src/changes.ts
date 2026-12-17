// 由 scripts/generate_changelog.py 生成，请修改 scripts/changes.txt。
export const changes = [
  {
    "date": "2026-12-18",
    "items": [
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "下单时检查门店营业状态，暂时无法确认时提示稍后重试。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "缩短重复打开菜单时的等待时间，改价和停售后及时更新商品。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "缓存短暂不可用时，菜单和报表可在系统容量内继续查询，过载时提示稍后重试。"
      }
    ]
  },
  {
    "date": "2026-12-17",
    "items": [
      {
        "kind": "优化",
        "tone": "improved",
        "text": "高峰期打开点餐首页时可复用整份菜单的菜品、口味和套餐数据，减少等待。"
      }
    ]
  },
  {
    "date": "2026-12-16",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "订单详情可按时间查看下单、支付、接单、派送、完成或取消进度。"
      }
    ]
  },
  {
    "date": "2026-12-15",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "可从点餐首页查看更新日志，了解每次更新的内容。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "减少某件商品的数量时，其他商品的修改操作更少需要等待。"
      }
    ]
  },
  {
    "date": "2026-12-14",
    "items": [
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "网页切换菜单分类时，页面不再左右跳动。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "减少加入购物车时的重复查询，统一结算时的购物袋校验。"
      }
    ]
  },
  {
    "date": "2026-12-13",
    "items": [
      {
        "kind": "优化",
        "tone": "improved",
        "text": "调整网页点餐首页的分类导航和菜单布局，减少菜单与购物车的重复请求。"
      },
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "加购和结算时重新核对商品、规格与价格，避免按旧价格下单。"
      }
    ]
  },
  {
    "date": "2026-12-06",
    "items": [
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "店铺打烊时隐藏菜单，并阻止从已打开的页面继续结算。"
      }
    ]
  },
  {
    "date": "2026-12-05",
    "items": [
      {
        "kind": "优化",
        "tone": "improved",
        "text": "缓存菜单分类和套餐饮品选项，减少重复加载。"
      }
    ]
  },
  {
    "date": "2026-12-04",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "网页和微信小程序均可退出登录。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "调整网页版布局和登录校验流程。"
      }
    ]
  },
  {
    "date": "2026-12-03",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "顾客可在订单中催单，商家可收到来单和催单提醒。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "下单成功后清理购物车，调整个人中心和最近订单的操作方式。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "调整网页登录流程，与小程序同步点餐功能。"
      }
    ]
  },
  {
    "date": "2026-12-02",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持添加商品、调整数量、清空购物车和管理收货地址。"
      },
      {
        "kind": "新增",
        "tone": "added",
        "text": "可提交订单、模拟支付，并查看订单详情和历史订单。"
      }
    ]
  },
  {
    "date": "2026-12-01",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持微信小程序登录、浏览商品、获取当前位置和预估配送时间。"
      }
    ]
  },
  {
    "date": "2026-11-30",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持查询店铺营业状态。"
      }
    ]
  }
]
