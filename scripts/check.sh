#!/usr/bin/env bash
# 只检查当前版本，不安装依赖、改写同步清单或调用发布流程。
set -euo pipefail
cd "$(dirname "$0")/.."
mode=${1:-quick}
case "$mode" in
  quick|full|integration|backend|frontend|redis|database) ;;
  *) echo '用法：bash scripts/check.sh quick|full|backend|frontend|integration|redis|database' >&2; exit 2 ;;
esac
python3 scripts/generate_changelog.py --check
if [[ -f scripts/public-sync.json ]]; then
  python3 scripts/check_public_sync.py
elif [[ -d public || -f scripts/check_public_sync.py ]]; then
  echo '完整版缺少同步清单' >&2
  exit 1
fi
# 快速模式用于 Stop Hook，避免自动启动外部服务。
if [[ $mode == quick ]]; then exit 0; fi
if [[ $mode == full || $mode == backend ]]; then bash scripts/verify-backend.sh unit; fi
if [[ $mode == full || $mode == frontend ]]; then bash scripts/verify-frontend.sh; fi
case "$mode" in
  integration) python3 scripts/isolated-redis.py integration ;;
  redis) python3 scripts/isolated-redis.py ;;
  database) bash scripts/verify-backend.sh database ;;
esac
