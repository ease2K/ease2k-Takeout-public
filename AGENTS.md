# 更新日志维护

- 每次新增功能、优化、修复或重构时，同步编辑 `scripts/changes.txt`。每项一行，格式为 `YYYY-MM-DD 范围 分类 正文`。按代码变更日期记录，同日相关改动合并，避免重复记录合并提交。
- 范围选 `管理端`、`顾客端`、`双端` 或 `仓库`。所有记录都会进入仓库日志。前端只展示对应端和双端的内容，用用户能理解的语言说明变化。技术细节另用仓库范围记录。分类选 `新增`、`优化`、`修复` 或 `重构`。
- 存在 `scripts/public-sync.json` 时只维护根目录源文件。专属记录在范围前加 `仅完整版/`，例如 `仅完整版/顾客端`。生成时会过滤这些记录并同步公开版。任何日志都不得包含凭证、个人信息或内部地址。
- 运行 `python3 scripts/generate_changelog.py`，将源文件与生成的仓库日志、双端数据一起交付。不要手改生成文件。交付前运行 `python3 scripts/generate_changelog.py --check`，存在同步清单时再运行 `python3 scripts/check_public_sync.py`。

## 执行与验收

- 核对 Git 根目录、分支和原有修改。完整版内的 public/ 只是公开版快照，不能证明独立仓库已更新。共享变更同步两版，避免把私有配置、地址、密钥和内部文件复制到公开版。未知差异先核对原因，不自动接受新摘要。
- 从当前版本根目录运行 bash scripts/check.sh quick 检查日志与同步。后端用 backend（JDK 21），前端用 frontend（已安装锁定依赖的 Node 22.12+），完整检查用 full。管理端构建含类型检查，顾客端执行 type-check、build:h5 和 build:mp-weixin。
- redis 模式需本机 redis-server，每次启动独立空实例。database 模式只在按 database/README.md 准备独立 p3_test 并明确设置 EASE2K_ISOLATED_TEST=yes 后运行。integration 验证数据库、Redis、缓存故障恢复与真实应用装配。普通测试不代表真实依赖验证。
- Hook 按任务前后工作区内容选取检查。无变化不构建，文档改动只核对日志和同步。完整版和 public/ 分别判断。后端模块、pom.xml 或 Maven 配置变动运行离线 Maven test。管理端运行 build。顾客端运行 type-check，按平台构建 H5 或微信小程序，共享源码构建两端。mp-weixin/ 是生成目录，直接修改产物不触发 Taro 构建。
- 失败最多自动继续一次。耗时检查没有运行前基线，先区分历史问题、依赖缺失和本轮回归，禁止改弱测试。超时或受阻时报告未验证项。Hook 不替代 full、真实依赖与业务验收。
- 交付前复查接口、授权、事务、缓存、异常处理器和公开版差异。每次仅在明确授权范围内推送、发布或部署。
