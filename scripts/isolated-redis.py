"""每次验证使用全新的本机 Redis，避免复用上轮的菜单缓存。"""
import os
import socket
import sys
import subprocess
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def run(mode):
    with tempfile.TemporaryDirectory() as folder:
        with socket.socket() as probe:
            probe.bind(('127.0.0.1', 0))
            port = probe.getsockname()[1]
        # 禁用持久化，仅终止本次子进程，不清空或关闭用户已有的实例。
        command = ['redis-server', '--bind', '127.0.0.1', '--port', str(port),
                   '--save', '', '--appendonly', 'no', '--dir', folder]
        server = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        try:
            # 等待本实例就绪，端口竞争导致启动失败时不连接其他实例。
            import select
            deadline = time.monotonic() + 10
            output = b''
            while b'Ready to accept connections' not in output:
                if server.poll() is not None or time.monotonic() >= deadline:
                    raise SystemExit('临时 Redis 启动失败，请检查 redis-server 和端口权限')
                if select.select([server.stdout], [], [], .2)[0]:
                    output += os.read(server.stdout.fileno(), 4096)
            # 保留一个绑定但没有监听的端口，故障测试不会误连其他 Redis。
            with socket.socket() as offline:
                offline.bind(('127.0.0.1', 0))
                env = dict(os.environ, EASE2K_TEST_REDIS_PORT=str(port),
                           EASE2K_TEST_OFFLINE_PORT=str(offline.getsockname()[1]))
                if mode == 'redis':
                    env['EASE2K_ISOLATED_TEST'] = 'yes'
                subprocess.run(['bash', 'scripts/verify-backend.sh', mode], cwd=ROOT, env=env, check=True)
        finally:
            server.terminate()
            try:
                server.wait(timeout=5)
            except subprocess.TimeoutExpired:
                server.kill()
                server.wait()


if __name__ == '__main__':
    mode = sys.argv[1] if len(sys.argv) == 2 else "redis"
    if len(sys.argv) > 2 or mode not in ("redis", "integration"):
        raise SystemExit("用法：python3 scripts/isolated-redis.py [redis|integration]")
    run(mode)
