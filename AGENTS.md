> 当前交付为 **r39（2026-12-22）**，主 jar `3e61627569c4…`（class major 69；JUnit 160/160；verify_all 182/7/2，7 项为缺 PIL/numpy 的环境项；真机 AI 自检 55/55）。build 265 及 r10–r38 为历史基线，权威版本号、哈希与测试数以 `CHANGELOG.md`、`AI-HANDOFF.md` 为准。

# AGENTS.md — 工程入口

Touhou Little Maid 26.1.2 → Minecraft 1.12.2 / Outlands 回移植工程。

接手先读：`README.md`（构建/安装）→ `AI-HANDOFF.md`（当前交付与历史）→ `CHANGELOG.md`（逐版改动）→ `HANDOVER.md` / `SOURCE-GUIDE.md`（架构细节）；`交接文档.md` 记录构建、架构与验证约定。历史版本与测试数字统一以 `CHANGELOG.md` / `PROJECT-FACTS.json` 为准。

## 工程内立即遵守

- **JDK 25** 是硬要求，产物 class major **69**；不要 `--release 8`、不要引入 JDK 8。
- 本目录是 git 仓库（`main` 分支，对应 GitHub `ca-yileina/touhou-little-maid-outlands`）。改前先 `git status` 确认干净，每轮一个 commit，改前不要假设能随意覆盖。
- 硬前置 `libs/SauriaLib-3.2.0-outlands-test.jar`（modid `geckolib3`），缺它主模组不加载。
- 判断对错的唯一标准是上游 26.1.2；旧 Java8 Forge 参考版已删除，不作基准。本仓库不附带上游源码，归档工作区的 `参考-上游26.1.2/` 或自行拉取 26.1.2 源码可作对照。
- **GECKO 永不走原生路径**，分派入口是 `client/GeoRenderMaid.java`。
- 不要重试已证伪的改法：handPose 大偏移、薄片 cull、cube 级旋转、`uv_size=0`、负 UV、raw-rot。详见 `HANDOVER.md` 与 `AI-HANDOFF.md` 的「常见坑」。
- 改代码前先跑 `python3 tools/verify_all.py` 记录基线；**静态断言不等于真机通过**。离线构建用 `tools/offline-gradle-init.gradle`（`TLM_PINNED_LIBS` + `TLM_UNIMINED_MAVEN`，依赖 `metadataSources { artifact() }`）。
- CI（GitHub Actions）默认跳过国内镜像，使用官方仓库；本地默认使用国内镜像，设置 `TLM_NO_CN_MIRROR=1` 可关闭。
- 玩家可见文本一律走 `TextComponentTranslation` + `zh_cn.lang` / `en_us.lang` 双语键；改完跑 `python3 tools/verify_lang_coverage.py`。
- 当前 r39 战斗口径：`MaidCombatLogic.ensureTaskWeapon` 四层门控保留 r38 的「空手不攻击」，同时恢复 r37 的主手有物品即走近战退路；不要退回 r38 过严实现，详见 `tools/verify_r39_fixes.py`。
