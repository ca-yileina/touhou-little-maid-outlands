# TLM 2.0.0 build193 — Java 质量门禁实跑与修复报告

> 本轮按 `java-coding-quality` 技能，以零侵入 `.qualitygate/` 包装工程实跑
> **PMD 7.14.0** + **SpotBugs 4.9.6.0 + FindSecBugs 1.14.0**，逐条核查后修复全部真实缺陷。
> 统一分级：Blocker（PMD P1 / SpotBugs rank1-4）、Critical（PMD P2 / rank5-9）**必须清零**。

## 一、环境与接入

- 构建栈：Gradle 9.8.2 + JDK25（字节码 major 69）+ 297 个 Java 文件。
- 零侵入：项目根建 `.qualitygate/`（pmd-pom / spotbugs-pom / pmd7-ruleset），
  `.gitignore` 追加一行；**项目 build.gradle 全程未改**。
- PMD 解析源码 AST 无需编译；SpotBugs 分析 `build/classes/java/main` 已编译字节码。
  两者均实跑成功（JDK25 字节码未导致 SpotBugs 失败；Forge/MCP 依赖未注入包装 pom，
  有 missing classes 警告，但 bug 模式与数据流检查仍工作）。

## 二、扫描结果总览

| 工具 | 初始告警 | Blocker | Critical | 修复后 |
|---|---|---|---|---|
| PMD 7 | 2090 | 3 (P1) | 73 (P2) | P1=0；P2 剩 71 均为核查误报 |
| SpotBugs | 181 | 1 (rank2) | 3 (rank6/7/7) | Blocker=0；Critical=0 |

## 三、已修复真实缺陷（8 项）

### SpotBugs Blocker/Critical（4 项，全部 CORRECTNESS）

| 级别 | 规则 | 文件:行 | 现象 | 修复 |
|---|---|---|---|---|
| Blocker rank2 | `DM_INVALID_MIN_MAX` | `MaidSleeping.java:192` | `radius=max(12,x)>=12`，`Math.min(6,radius)` 恒等于 6，无效表达 | 直接写死 `6.0D` 并注释 |
| Critical rank6 | `NP_NULL_ON_SOME_PATH` | `MaidInventory.java:120` | `setInventorySlotContents` 存 null 转 EMPTY，但下一行 `!stack.isEmpty()` 对原始 null 解引用 → **真实 NPE** | 先归一化 `normalized`，后续统一用 normalized |
| Critical rank7 | `RV_ABSOLUTE_VALUE_OF_HASHCODE` | `SkinPackDownloader.java:162` | `Math.abs(Integer.MIN_VALUE)` 仍为负，文件名带负号 | 改 `Integer.toUnsignedString(hashCode)` |
| Critical rank7 | `FL_FLOATS_AS_LOOP_COUNTERS` | `AutoShot.java:820` | 浮点 `d += 0.5` 作循环计数器 | 改整数 `i=0..7`, `d=i*0.5` |

### PMD P1（4 项）

| 规则 | 文件:行 | 现象 | 修复 |
|---|---|---|---|
| `UnsynchronizedStaticFormatter` | `GuiMaidMain.java:107` | 静态 `DecimalFormat` 非线程安全 | `ThreadLocal<DecimalFormat>` |
| `UnsynchronizedStaticFormatter` | `SkinPackInfo.java:51` | 静态 `SimpleDateFormat` 非线程安全（下载线程+渲染线程） | `ThreadLocal<SimpleDateFormat>` |
| `EmptyCatchBlock` | `MaidModelCatalog.java:187` | 动画清单读取异常被吞 | 补 `LOGGER.debug`（带模型 id） |
| `PreserveStackTrace` | `SkinPackDownloader.java:199`(P2) | 双线路失败只拼 message，丢失根因堆栈 | primary 作 cause、backup 作 suppressed |

## 四、判定为误报、未改（有证据）

| 规则 | 数量 | 判定依据 |
|---|---|---|
| `AvoidCatchingGenericException` | 42 | 全部是刻意容错兜底：NBT 脏数据降级、反射失败、单条下载失败隔离，均有注释 |
| `NonExhaustiveSwitch` | 7 | 枚举已穷举（Kind 3 值 / Schedule 3 值 / Cell 全覆盖），箭头语法；加 default 反而掩盖未来枚举新增 |
| `ReturnEmptyCollectionRatherThanNull` | 8 | 返回 `byte[]`/`int[]` 数组，"无数据返回 null"是明确 API 契约，调用方均已判空；PMD 把数组当 Collection |
| `CompareObjectsWithEquals` | 3 | `fresh==this`、`t.getCause()!=t`（防环）、`model==missing` 都是**正确的引用比较** |
| `LiteralsFirstInComparisons` | 9 | 风格项，`id` 等已判空，无 NPE 风险 |
| `PreserveStackTrace` (Json) | 2 | 自研解析器主动抛带位置的友好错误，`NumberFormatException` 内部堆栈对用户无价值且暴露细节 |
| `MS_*`/`AT_*`/`EI_EXPOSE_*`/`VO_VOLATILE_INCREMENT` 等 | 其余 | rank≥10（Major/Minor）规范/并发项：Forge 实体字段、统计计数，非功能缺陷 |

## 五、验证

- `compileJava`：BUILD SUCCESSFUL。
- 双扫描器复扫：**SpotBugs Blocker 0 / Critical 0；PMD P1 0**。
- 全量契约：93 PASS / 0 FAIL / 13 SKIP。
- 新增 `verify_quality_gate_fix.py`：10 PASS / 0 FAIL（固化 8 项修复）。
- 最终 jar 重建，晚于所有源码修改。

## 六、`.qualitygate/` 说明

该目录已加入 `.gitignore`，仅用于本地/CI 门禁实跑，不影响 Mod 运行与发布产物。
如需团队共享，可询问后将 PMD/SpotBugs 插件持久化进 build.gradle（本轮未做，保持零侵入）。
