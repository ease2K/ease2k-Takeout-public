"""只检查新增行，不打印可能含凭据的代码。此检查不替代人工审查。"""
import os
import re
import subprocess
from pathlib import Path


def git(*args):
    return subprocess.check_output(['git', *args])


def check():
    # 完整版和公开版分别使用 SHA-1 与 SHA-256 Git 对象格式。
    hash_length = {'sha1': 40, 'sha256': 64}[git('rev-parse', '--show-object-format').decode().strip()]
    base = os.getenv('BASE_SHA', '')
    if not base or base == '0' * hash_length:
        # 手动触发检查最后一次提交，首个提交从空树开始。
        parents = git('rev-list', '--parents', '-n', '1', 'HEAD').split()
        base = parents[1].decode() if len(parents) > 1 else subprocess.check_output(
            ['git', 'hash-object', '-t', 'tree', '--stdin'], input=b'').strip().decode()
    if len(base) != hash_length or not re.fullmatch('[0-9a-f]+', base):
        raise SystemExit('无效的比较基线')
    paths = git('diff', '--name-only', '-z', '--diff-filter=ACMRT', base, 'HEAD').split(b'\0')
    errors = []
    for item in filter(None, paths):
        name = item.decode()
        path = Path(name)
        if (path.name == '.env' or path.name.startswith('.env.') and not name.endswith(('.example', '.sample'))
                or path.suffix.lower() in {'.key', '.p12', '.pfx', '.jks'}):
            errors.append((name, 0, '疑似私密配置'))
            continue
        # 仅检查新增文本，旧代码按业务改动逐步治理。
        diff = git('--literal-pathspecs', 'diff', '--no-ext-diff', '--no-textconv', '-U0', base, 'HEAD', '--', name)
        line = 0
        for row in diff.decode(errors='replace').splitlines():
            hunk = re.match(r'@@ .*?\+(\d+)', row)
            if hunk:
                line = int(hunk[1])
            elif line and row.startswith('+'):
                if re.search(r'-----BEGIN [A-Z ]*PRIVATE KEY-----|gh[pousr]_[a-zA-Z0-9]{36}|AKIA[A-Z0-9]{16}', row):
                    errors.append((name, line, '疑似密钥'))
                if path.suffix == '.java':
                    if re.match(r'^\+\s*/\*\*.*\*/', row):
                        errors.append((name, line, '请用多行 Javadoc'))
                    if re.search(r'\bResult\.fail\(\s*"|throw new \w+Exception\(\s*"', row):
                        print(f'请复核业务消息常量 {name!r} 第 {line} 行')
                line += 1
    for name, line, issue in errors:
        print(f'{issue} {name!r} 第 {line} 行')
    if errors:
        raise SystemExit(1)


if __name__ == '__main__':
    check()
