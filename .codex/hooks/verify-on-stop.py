"""按会话对比工作区，检查本轮涉及的版本和模块，最多要求一次纠错。"""
import hashlib
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[2]
# 命令固定在代码中，文件名和构建输出均不进入 shell 或后续提示。
COMMANDS = {
    'Maven 测试': 'bash scripts/verify-backend.sh test',
    '管理端构建': 'npm --prefix ease2k-admin-web run build',
    '顾客端类型': 'npm --prefix ease2k-customer-app run type-check',
    'H5 构建': 'npm --prefix ease2k-customer-app run build:h5',
    '小程序构建': 'npm --prefix ease2k-customer-app run build:mp-weixin',
}
QUICK = {
    '更新日志': 'python3 scripts/generate_changelog.py --check',
    '双版同步': 'python3 scripts/check_public_sync.py',
}


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT, timeout=10)


def tasks(name):
    """按源码、资源和构建配置选择检查，跳过独立说明文档。"""
    if name.endswith(('.md', '.mdx', '.rst')):
        return ()
    if name in ('pom.xml', 'scripts/verify-backend.sh') or name.startswith(
            ('.mvn/', 'ease2k-common/', 'ease2k-pojo/', 'ease2k-server/')):
        return ('Maven 测试',)
    if name.startswith('ease2k-admin-web/'):
        return ('管理端构建',)
    if name.startswith('ease2k-customer-app/'):
        if name.endswith('/project.config.json') or '.weapp.' in name:
            return ('顾客端类型', '小程序构建')
        if '.h5.' in name or name.endswith('/index.html'):
            return ('顾客端类型', 'H5 构建')
        # Taro 共享代码同时供两个平台使用。
        return ('顾客端类型', 'H5 构建', '小程序构建')
    return ()


def snapshot():
    # 直接比较工作树内容，覆盖新增、删除、改名、已暂存和本轮提交。
    # 仅持久化路径摘要、内容摘要与固定任务名，删除后仍能判定受影响模块。
    result = {}
    for raw in set(git('ls-files', '-co', '--exclude-standard', '-z').split(b'\0')) - {b''}:
        name = os.fsdecode(raw)
        path = ROOT / name
        if path.is_symlink():
            data = os.fsencode(os.readlink(path))
        elif path.is_file():
            data = path.read_bytes()
        else:
            continue
        prefix = 'public/' if name.startswith('public/') else ''
        result[hashlib.sha256(raw).hexdigest()] = [
            hashlib.sha256(data).hexdigest(), [prefix + job for job in tasks(name[len(prefix):])]]
    return result


def selected(before, after):
    # 按版本去重。同一端改多个文件也只运行一次。
    return {job for key in before.keys() | after.keys() if before.get(key) != after.get(key)
            for job in (after.get(key) or before[key])[1]}


def execute(directory, command, timeout):
    # 不自动下载依赖或启动外部服务。超时终止本次检查的进程组，避免残留构建。
    if timeout <= 0:
        return '未执行（超时）'
    try:
        process = subprocess.Popen(command.split(), cwd=directory, start_new_session=True,
                                   env=dict(os.environ, CHECK_OFFLINE='1', CI='true', npm_config_offline='true'),
                                   stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except OSError:
        return '无法启动'
    try:
        return '通过' if process.wait(timeout=timeout) == 0 else '失败'
    except subprocess.TimeoutExpired:
        try:
            os.killpg(process.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
        process.wait()
        return '超时'


def quick():
    return {label: execute(ROOT, cmd, 30) for label, cmd in QUICK.items()
            if label != '双版同步' or (ROOT / 'public').exists() or (ROOT / 'scripts/public-sync.json').exists()}


def run(event):
    sid = hashlib.sha256(event['session_id'].encode()).hexdigest()
    state = Path(git('rev-parse', '--absolute-git-dir').decode().strip()) / ('codex-check-' + sid)
    if event['hook_event_name'] == 'UserPromptSubmit':
        # 基线只跑快速检查，避免每次提问触发 Maven 或前端构建。
        files = snapshot()
        previous = json.loads(state.read_text()) if state.is_file() else {}
        # 连续咨询且文件未变时复用快速检查基线，避免再次运行脚本。
        baseline = previous['quick'] if previous.get('files') == files else quick()
        state.write_text(json.dumps({'files': files, 'quick': baseline}))
        return {}
    if not state.is_file():
        return {'systemMessage': '无工作区基线，请手动验证改动。'}
    data = json.loads(state.read_text())
    before = data['files']
    after = snapshot()
    if before == after:
        return {}
    results = quick()
    jobs = selected(before, after)
    # 预留快速检查和输出时间，超过预算的检查明确报告未完成。
    deadline = time.monotonic() + 390
    commands = {}
    for prefix in ('', 'public/'):
        for label, cmd in COMMANDS.items():
            key = prefix + label
            if key not in jobs:
                continue
            commands[key] = ('cd public && ' if prefix else '') + cmd
            results[key] = execute(ROOT / prefix, cmd, min(120, deadline - time.monotonic()))
    summary = '；'.join(key + ' ' + value for key, value in results.items())
    failed = [key for key, value in results.items() if value != '通过']
    if not failed:
        state.write_text(json.dumps({'files': after, 'quick': {k: results[k] for k in data['quick']}}))
        return {'systemMessage': summary}
    rerun = list(dict.fromkeys(commands.get(key, 'bash scripts/check.sh quick') for key in failed))
    message = summary + '。在仓库根目录分别复查：' + '；'.join(rerun)
    # 快速检查有基线；耗时任务按需运行，失败不能直接归因于本轮。
    if event.get('stop_hook_active') or all(data['quick'].get(k) != '通过' and k in QUICK for k in failed):
        return {'systemMessage': message + '。已有失败或已续跑，请核实未完成项。'}
    return {'decision': 'block', 'reason': message + '。仅修复本轮引入且已授权的问题并复测。保护原有修改，不放宽断言或接受未知差异。既有故障、缺依赖或受阻时如实报告。'}


if __name__ == '__main__':
    try:
        print(json.dumps(run(json.load(sys.stdin)), ensure_ascii=False))
    except (OSError, ValueError, TypeError, KeyError, subprocess.SubprocessError):
        print(json.dumps({'systemMessage': '自动检查异常，请手动验证本轮变更。'}))
