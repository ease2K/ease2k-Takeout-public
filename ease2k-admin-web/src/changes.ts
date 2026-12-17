// 由 scripts/generate_changelog.py 生成，请修改 scripts/changes.txt。
export const changes = [
  {
    "date": "2026-12-18",
    "items": [
      {
        "kind": "优化",
        "tone": "improved",
        "text": "缓存短暂不可用时，菜单和报表可在系统容量内继续查询，过载时提示稍后重试。"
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
      },
      {
        "kind": "新增",
        "tone": "added",
        "text": "工作台可查看今日新订单、完成及取消数量、完成订单营业额和商品销量前十。"
      }
    ]
  },
  {
    "date": "2026-12-15",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "点击顶部的更新日志，即可查看工作台的历次变化。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "优化订单查询、按菜品查找套餐和分类排序。"
      }
    ]
  },
  {
    "date": "2026-12-14",
    "items": [
      {
        "kind": "优化",
        "tone": "improved",
        "text": "简化订单统计查询，统一分页参数校验。"
      }
    ]
  },
  {
    "date": "2026-12-13",
    "items": [
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "超时自动完成仅适用于已付款且正在派送的订单。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "批量删除菜品时检查套餐饮品引用，避免误删仍在使用的饮品。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "减少报表和菜单查询次数，改进订单批量处理。"
      }
    ]
  },
  {
    "date": "2026-12-06",
    "items": [
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "修复修改分类、菜品和套餐后菜单缓存更新异常的问题。"
      }
    ]
  },
  {
    "date": "2026-12-05",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "在通知中心集中查看新订单和催单消息。"
      },
      {
        "kind": "新增",
        "tone": "added",
        "text": "管理员可调整员工权限、删除员工，并在新增员工时生成随机强密码。"
      },
      {
        "kind": "优化",
        "tone": "improved",
        "text": "更新员工密码要求，缓存营业额、用户、订单及销量前十的统计结果。"
      }
    ]
  },
  {
    "date": "2026-12-04",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持查看用户和订单统计，并导出 Excel 报表。"
      },
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持管理菜品分类和修改员工密码，完善订单处理页面。"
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
        "kind": "新增",
        "tone": "added",
        "text": "支持按日期查看营业额。"
      }
    ]
  },
  {
    "date": "2026-11-30",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "可将店铺切换为营业中或已打烊。"
      }
    ]
  },
  {
    "date": "2026-11-29",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持查看、修改和删除菜品，编辑菜品口味。"
      },
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "编辑菜品时可以清空原有口味。"
      }
    ]
  },
  {
    "date": "2026-11-28",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "接入管理端页面，支持分页查询、编辑和启停员工账号。"
      },
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持管理分类、新增菜品和分页浏览菜品。"
      }
    ]
  },
  {
    "date": "2026-11-27",
    "items": [
      {
        "kind": "新增",
        "tone": "added",
        "text": "支持创建员工账号。"
      }
    ]
  },
  {
    "date": "2026-11-26",
    "items": [
      {
        "kind": "修复",
        "tone": "fixed",
        "text": "加强员工登录校验。"
      }
    ]
  }
]
