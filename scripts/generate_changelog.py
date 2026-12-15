"""按日期和读者生成仓库与前端日志，支持在独立公开仓库运行。"""

import argparse
from datetime import date
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path("scripts/changes.txt")
MANIFEST = ROOT / "scripts/public-sync.json"
APPS = {"管理端": "ease2k-admin-web", "顾客端": "ease2k-customer-app"}
TYPES = {"新增": "added", "优化": "improved", "修复": "fixed", "重构": "changed"}


def read_changes():
    """先校验所有记录，防止拼错范围后把专属内容写入公开版。"""
    changes = []
    for number, line in enumerate((ROOT / SOURCE).read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            day, target, kind, message = line.split(maxsplit=3)
            if date.fromisoformat(day).isoformat() != day or kind not in TYPES:
                raise ValueError
            audience = target.removeprefix("仅完整版/")
            if audience not in (*APPS, "仓库", "双端"):
                raise ValueError
        except ValueError:
            raise SystemExit(f"{SOURCE} 第 {number} 行的日期、范围、分类或正文无效") from None
        changes.append((day, audience, kind, message, target != audience))
    if not changes:
        raise SystemExit("更新日志不能为空")
    return sorted(changes, key=lambda row: row[0], reverse=True)


def render(changes):
    """同一天保持源文件顺序，前端只打包与当前读者有关的内容。"""
    markdown = ["# 更新日志", "", "按代码变更日期倒序整理，同日相关提交合并展示。日期不代表上线时间。"]
    feeds = {name: {} for name in APPS}
    previous = None
    for day, audience, kind, message, private in changes:
        if day != previous:
            markdown.extend(["", f"## {day}", ""])
            previous = day
        label = "仅完整版 · " if private else ""
        markdown.append(f"- **{kind}** · {label}{audience} · {message}")
        for name, feed in feeds.items():
            if audience in (name, "双端"):
                feed.setdefault(day, []).append({"kind": kind, "tone": TYPES[kind], "text": message})

    files = {Path("CHANGELOG.md"): "\n".join(markdown) + "\n"}
    for name, folder in APPS.items():
        days = [{"date": day, "items": items} for day, items in feeds[name].items()]
        files[Path(folder) / "src/changes.ts"] = (
            "// 由 scripts/generate_changelog.py 生成，请修改 scripts/changes.txt。\n"
            "export const changes = " + json.dumps(days, ensure_ascii=False, indent=2) + "\n"
        )
    return files


def outputs():
    changes = read_changes()
    files = render(changes)
    if not MANIFEST.exists():
        if any(row[-1] for row in changes):
            raise SystemExit("缺少同步清单，不能生成完整版专属记录")
        return files

    # 公开版保留独立生成能力，源数据和生成物均排除专属条目。
    shared = [row for row in changes if not row[-1]]
    public = render(shared)
    public[SOURCE] = "".join(" ".join(row[:4]) + "\n" for row in shared)
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    known = manifest["differences"]
    for path, content in public.items():
        files[Path("public") / path] = content
        main = files[path] if path in files else (ROOT / path).read_text(encoding="utf-8")
        # 仅维护日志文件的摘要，其他项目差异仍由同步检查独立把关。
        if main == content:
            known.pop(str(path), None)
        else:
            known[str(path)] = {
                "main": hashlib.sha256(main.encode()).hexdigest(),
                "public": hashlib.sha256(content.encode()).hexdigest(),
            }
    files[MANIFEST] = json.dumps(manifest, ensure_ascii=False, indent=2) + "\n"
    return files


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="只检查生成结果，不写入文件")
    args = parser.parse_args()
    stale = []
    for name, content in outputs().items():
        path = ROOT / name
        if path.is_file() and path.read_bytes() == content.encode():
            continue
        if args.check:
            stale.append(str(name))
        else:
            path.write_text(content, encoding="utf-8")
    if stale:
        raise SystemExit("更新日志未同步：" + "、".join(stale))
    print("更新日志检查通过" if args.check else "更新日志已生成")
