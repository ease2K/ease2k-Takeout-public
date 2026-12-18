#!/usr/bin/env bash
# 管理端没有独立类型检查入口，顾客端分别检查类型及 H5、小程序打包。
set -euo pipefail
cd "$(dirname "$0")/.."
npm --prefix ease2k-admin-web run build
npm --prefix ease2k-customer-app run type-check
npm --prefix ease2k-customer-app run build:h5
npm --prefix ease2k-customer-app run build:mp-weixin
