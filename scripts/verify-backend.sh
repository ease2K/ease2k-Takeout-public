#!/usr/bin/env bash
# 本地优先使用 JDK 21 与用户指定的 Maven，兼容 IDEA 自带版本。
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $(uname -s) == Darwin ]]; then
  jdk=$(/usr/libexec/java_home -F -v 21)
  export JAVA_HOME="$jdk"
fi
maven=${MAVEN_CMD:-mvn}
if [[ -z ${MAVEN_CMD:-} ]] && ! command -v mvn >/dev/null; then
  maven="/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn"
fi
args=(-B -ntp)
if [[ ${CHECK_OFFLINE:-0} == 1 ]]; then args+=(-o); fi
mode=${1:-unit}
# Hook 只跑常规测试，完整构建仍使用 verify。
if [[ $mode == test ]]; then
  exec "$maven" "${args[@]}" test
fi
if [[ $mode == unit ]]; then
  exec "$maven" "${args[@]}" verify
fi
# 集成测试会写入数据，只接受明确指定的本机隔离服务。
case "$mode" in redis|database|integration) ;; *) exit 2 ;; esac
[[ ${EASE2K_ISOLATED_TEST:-} == yes ]] || { echo '请先确认独立测试服务，设置 EASE2K_ISOLATED_TEST=yes' >&2; exit 2; }
check_port() {
  [[ $1 =~ ^[1-9][0-9]{0,4}$ && $1 -le 65535 ]] || { echo '缺少有效测试端口' >&2; exit 2; }
}
if [[ $mode != redis ]]; then
  check_port "${EASE2K_TEST_PORT:-}"
  : "${EASE2K_TEST_USER:?缺少独立库账号}" "${EASE2K_TEST_PASSWORD:?缺少独立库密码}"
fi
if [[ $mode != database ]]; then check_port "${EASE2K_TEST_REDIS_PORT:-}"; fi
if [[ $mode == integration ]]; then
  check_port "${EASE2K_TEST_OFFLINE_PORT:-}"
  [[ $EASE2K_TEST_OFFLINE_PORT != "$EASE2K_TEST_REDIS_PORT" ]] || exit 2
fi
# 多模块允许上游无用例，另查 server 报告，防止跳过或复用旧报告。
run_case() {
  [[ -f "ease2k-server/src/test/java/com/ease2k/$1.java" ]] || exit 2
  local name=${1##*/}
  shift
  local started=$(python3 -c 'import time;print(time.time_ns())')
  "$maven" "${args[@]}" -pl ease2k-server -am -Dtest="$name" -Dsurefire.failIfNoSpecifiedTests=false "$@" test
  python3 - "$name" "$started" <<'PY'
import pathlib, sys, xml.etree.ElementTree as ET
files=list(pathlib.Path('ease2k-server/target/surefire-reports').glob('TEST-*.'+sys.argv[1]+'.xml'))
if len(files)!=1 or files[0].stat().st_mtime_ns < int(sys.argv[2]) or not any(case.find('skipped') is None for case in ET.parse(files[0]).iter('testcase')):
    raise SystemExit('未找到实际执行的集成测试')
PY
}
if [[ $mode != redis ]]; then run_case DatabaseIT; fi
if [[ $mode != database ]]; then run_case service/MenuRedisTest -Dmenu.test.redis.port="$EASE2K_TEST_REDIS_PORT"; fi

# 故障恢复与真实应用装配都依赖 MySQL 和独立 Redis。
if [[ $mode == integration ]]; then
  run_case cache/CacheRecoveryIT -Dmenu.test.redis.port="$EASE2K_TEST_REDIS_PORT" -Dcache.test.offline="$EASE2K_TEST_OFFLINE_PORT"
  run_case cache/CacheApplicationIT -Dmenu.test.redis.port="$EASE2K_TEST_REDIS_PORT"
fi
