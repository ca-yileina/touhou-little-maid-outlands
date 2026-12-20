> 当前交付为 **r34（2026-12-20）**，主 jar `fa09589bb14c`（class major 69；JUnit 162/162；verify_all 179/7/2，7 项为缺 PIL/numpy 的环境项）。build 265 及 r10–r33 均为**历史基线**，权威版本号/哈希/测试数以 `../PROJECT-FACTS.json` 的 `validation.release_history` 与 `CHANGELOG.md` 为准。
> **第一优先阅读：`../AI-HANDOFF.md`（权威交接）** → `../PROJECT-FACTS.json` → `../00-build265.txt`（仅 build265 历史）。下文包含旧版记录，历史版本号、待办和测试数字仅适用于对应版本。

# AGENTS.md — 工程目录入口

Touhou Little Maid 26.1.2 → Minecraft 1.12.2 / Outlands 回移植工程，内部构建 **build 265**。

**接手必读（包根，上一级目录）**：`../AI-HANDOFF.md`（权威交接）、`../00-build265.txt`、`../PROJECT-FACTS.json`、`../AGENTS.md`；长期背景/已证伪清单见 `../02-AI接手指南.md` 与 `../03-当前主要问题清单.md`（主体写于旧 build，冲突时以 `AI-HANDOFF.md` 为准）。

## 工程内立即遵守

- **JDK 25** 是硬要求，产物 class major **69**；不要 `--release 8`、不要引入 JDK 8。
- 本工程根**没有 git 仓库**，改前自行备份，不要假设能 `git checkout` 回滚。
- 硬前置 `libs/SauriaLib-3.2.0-outlands-test.jar`（modid `geckolib3`），缺它主模组不加载。
- 判断对错的唯一标准是上游 26.1.2（`../参考-上游26.1.2/`）；旧 Java8 Forge 参考版已删除，不作基准。
- **GECKO 永不走原生路径**，分派入口是 `client/GeoRenderMaid.java`。
- 不要重试已证伪的改法：handPose 大偏移、薄片 cull、cube 级旋转、`uv_size=0`、负 UV、raw-rot。详见 `../02-AI接手指南.md` 第 5 节。
- 改代码前先跑 `python3 tools/verify_all.py` 记录基线；**静态断言不等于真机通过**。离线构建用 `tools/offline-gradle-init.gradle`（本地 pinned-libs + unimined maven，依赖 `metadataSources { artifact() }`）。
- build 265 已完成构建 / JUnit 64 / 全量门禁 157 通过、7 项环境缺 PIL/numpy 失败、2 跳过（专项 verify_water_creeper 47、verify_creeper_kite 42、verify_manual_port 22、verify_backpack_model_render 27、verify_backpack_display 24）；本轮修复水中行为、苦力怕避让/恐慌、Patchouli 手册联动、装备背包渲染（最新 GECKO 背包 translate(0,-0.5,0.25)）。未启动客户端，实际表现仍需真机确认，不得伪称已验证。
- 玩家可见文本一律走 `TextComponentTranslation` + `zh_cn.lang` / `en_us.lang` 双语键；改完跑 `python3 tools/verify_lang_coverage.py`。
