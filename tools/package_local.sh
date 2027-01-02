#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -ne 3 ] || [[ ! "$1" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}-r[0-9]+$ ]]; then
    printf '用法：bash tools/package_local.sh <YYYY-MM-DD-rN> <归档根目录> <验证日志目录>\n' >&2
    exit 2
fi

revision=$1
destination=$(cd "$2" && pwd)
evidence=$(cd "$3" && pwd)
project=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
replace_existing=${TLM_PACKAGE_REPLACE:-0}
cd "$project"
name="TLM-2.0.0-outlands-$revision"
tag_suffix=${revision#*-}
main_jar=touhou_little_maid-2.0.0-outlands.jar
dependency=SauriaLib-3.2.0-outlands-test.jar
test -s "build/libs/$main_jar"
test -s "libs/$dependency"
test -s "$evidence/验证摘要.txt"
test -s "$evidence/PROJECT-FACTS.json"
test -s "安装说明.txt"
test -s "上手指南.txt"
test -s "LICENSE.md"
test -s "tools/offline-gradle-init.gradle"

folders=(03-安装包 02-源码包 01-交接包)
names=("$name" "$name-src" "$name-handoff")
for index in "${!names[@]}"; do
    mkdir -p "$destination/${folders[index]}"
    archive="$destination/${folders[index]}/${names[index]}.zip"
    if [ -e "$archive" ] || [ -e "$archive.sha256" ]; then
        if [ "$replace_existing" != "1" ]; then
            printf '拒绝覆盖已有归档：%s（如确需替换同一版本，请设置 TLM_PACKAGE_REPLACE=1）\n' "$archive" >&2
            exit 1
        fi
        printf '将替换同版本旧归档：%s\n' "$archive" >&2
    fi
done

staging=$(mktemp -d "$destination/.tlm-package.XXXXXX")
trap 'rm -r -- "$staging"' EXIT
install_root="$staging/$name"
source_root="$staging/$name-src"
handoff_root="$staging/$name-handoff"
mkdir -p "$install_root/mods" "$source_root/工程" "$handoff_root/验证"
main_sha=$(sha256sum "build/libs/$main_jar" | awk '{print $1}')
dep_sha=$(sha256sum "libs/$dependency" | awk '{print $1}')

cp -- "build/libs/$main_jar" "libs/$dependency" "$install_root/mods/"
cp -- LICENSE.md 上手指南.txt 安装说明.txt "$install_root/"
cp -R -- "$evidence/." "$install_root/验证/"
rm -f -- "$install_root/验证/package.log"

git ls-files -z --cached --others --exclude-standard | sort -zu | while IFS= read -r -d '' path; do
    if [ -f "$path" ]; then printf '%s\0' "$path"; fi
done | tar --null -T - -cf - | tar -xf - -C "$source_root/工程"
cp -- README.md 精简说明.txt 安装说明.txt 上手指南.txt LICENSE.md "$source_root/"

cp -- AGENTS.md CHANGELOG.md HANDOVER.md SOURCE-GUIDE.md 交接文档.md 上手指南.txt "$handoff_root/"
cp -- AI-HANDOFF.md "$handoff_root/00-AI交接-START-HERE.md"
cp -- "$evidence/PROJECT-FACTS.json" "$handoff_root/PROJECT-FACTS.json"
cp -- tools/offline-gradle-init.gradle "$handoff_root/离线构建-init.gradle"
cp -R -- "$evidence/." "$handoff_root/验证/"
rm -f -- "$handoff_root/验证/package.log"

cat > "$handoff_root/接手路线图-5分钟.md" <<EOF
# 接手路线图（5 分钟版）· $revision

> 当前交付 **$revision（2027-01-02）** 已发布为 tag \`v2.0.0-outlands-$tag_suffix\`，GitHub main 与 Release 已同步；
> Release：https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68
>
> 主 jar SHA-256：\`$main_sha\`（class major 69）；硬前置 SauriaLib SHA-256：\`$dep_sha\`。
> 回退首选 **r61**（含手办/雕像/凿子与 r53–r61 全部功能，主 jar \`dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe\`），
> r52 及更早、r62–r67 归档均原样保留。
> 权威说明：本包 \`00-AI交接-START-HERE.md\`（等同仓库 \`AI-HANDOFF.md\`）、\`验证/验证摘要.txt\` 与 \`PROJECT-FACTS.json\`。

## 1. 先记住

1. **源码真源**是 GitHub 仓库与本地 git 工作树：\`https://github.com/ca-yileina/touhou-little-maid-outlands\`，工作树 \`/home/Gold/Videos/touhou-little-maid-outlands\`。
2. **不要删** \`TLM-check.edDUUK/pinned-libs/\`（离线依赖）、\`libs/SauriaLib-3.2.0-outlands-test.jar\`（硬前置，modid geckolib3）、r31–r67 历史包与 \`.归档-r62至r67/\`。
3. **JDK 25 硬要求**，产物 class major 69；不要 \`--release 8\` 或降级 JDK 8。
4. **静态通过 ≠ 真机通过**：$revision 本轮只做离线构建、JUnit 303/303、verify_all 194/11/2/0；**未跑真机**，最近真机全量基线为 r58 FLAT/DEFAULT 102/102（含已移除的手办/雕像/凿子，不代表 $revision 真机通过）。

## 2. 按顺序读

| 顺序 | 文件 | 内容 |
|---|---|---|
| 1 | \`00-AI交接-START-HERE.md\` | $revision 交付、验证数字、常见坑、文件地图 |
| 2 | \`AGENTS.md\` | 改代码前必守硬约束 |
| 3 | \`PROJECT-FACTS.json\` | 机器基线（jar 哈希、测试数字） |
| 4 | \`CHANGELOG.md\` | 逐版具体改动（含 $revision 移除范围） |
| 5 | \`HANDOVER.md\` / \`SOURCE-GUIDE.md\` | 架构、AI 设计、已证伪清单 |

## 3. $revision 快照

- 以 r61 为主线，完整保留 r53–r61 全部功能（深水 AI、野餐篮/5×5 野餐垫/零食柜、三槽岗位/河童罗盘/小号/狐狸卷轴、隙间过滤与 36 槽禁用 GUI、女仆自动备份与 \`/tlm backup get\` 照片恢复）。
- 完整移除手办/雕像/凿子（14 个 Java 类、对应资源、中英语言键、第 4 创造页签、相关成就、自检 99–101 题）；自检代码现为 107 题（0–106），备份题为第 106 题。需要手办/雕像/凿子请回退 r61。
- JUnit **303/303**（53 类，0 失败/0 错误/0 跳过）；\`verify_all\` **194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（207 脚本，与 r61 基线完全一致，无新增失败）。

## 4. 标准流程

1. 仓库根 \`git status\` 确认干净；跑 \`python3 tools/verify_all.py\` 记基线。
2. 改代码 → 补 \`tools/verify_*.py\` / JUnit → 构建 + test + 全量门禁。
3. 更新 \`CHANGELOG.md\`、\`AI-HANDOFF.md\`、\`安装说明.txt\`，同步证据目录与归档索引。
4. commit 并推送，按需打 tag 触发 Actions 自动发布 Release。

## 5. 本机离线构建

\`\`\`bash
cd /home/Gold/Videos/touhou-little-maid-outlands
export JAVA_HOME=/home/Gold/Music/tools/jdk-25.0.5.1+2
export PATH="\$JAVA_HOME/bin:\$PATH"
export TLM_PINNED_LIBS=/home/Gold/Pictures/TLM-check.edDUUK/pinned-libs
export TLM_UNIMINED_MAVEN=/home/Gold/.gradle/caches/unimined/maven
/home/Gold/.gradle/wrapper/dists/gradle-9.9.2-bin/cb7omuct70ooawtutvwv54t0p/gradle-9.9.2/bin/gradle \\
  --offline --no-daemon --init-script 离线构建-init.gradle jar test
\`\`\`
EOF
cat > "$handoff_root/提示词-给下一位AI.md" <<EOF
# 给下一位接手 AI 的提示词（$revision / 2027-01-02）

> 用法：把下面 \`=====\` 之间的整段文本作为新会话第一条消息发给下一个 AI。
> 事实以 \`00-AI交接-START-HERE.md\`（仓库 \`AI-HANDOFF.md\`）、\`PROJECT-FACTS.json\`、\`CHANGELOG.md\` 为准。

=====

你是 Touhou Little Maid 26.1.2 → Minecraft 1.12.2 / Outlands 回移植工程的接手 AI。

## 0. 当前状态（$revision，2027-01-02 已发布）
- $revision 以 r61 为主线，完整保留 r53–r61 全部功能，并按要求完整移除手办/雕像/凿子：
  删除 14 个 Java 类、对应 blockstates/models/textures/advancements/Patchouli 条目与中英语言键，
  移除第 4 创造页签与相关成就钩子；自检删除 99–101 三题后前移为 107 题（0–106）。
- 野餐篮、5×5 野餐垫、零食柜与 r53–r61 其余功能全部保留；旧存档残留 garage_kit/statue/chisel 不再有注册行为。
- 主 jar SHA-256：\`$main_sha\`（class major 69）；硬前置 SauriaLib \`$dep_sha\`。
- 验证：JUnit 303/303（53 类）；verify_all 194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT（207 脚本，与 r61 基线一致）；
  **本轮未跑真机**，最近真机全量基线为 r58 FLAT/DEFAULT 102/102（含已移除内容，不代表 $revision 通过）。
- 已推送 GitHub main，tag \`v2.0.0-outlands-r68\`，Release：
  https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68
- 回退首选 r61（含手办/雕像/凿子与 r53–r61 全部功能，主 jar
  \`dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe\`）；r52 及更早保留；r62–r67 归档至
  \`/home/Gold/Pictures/.归档-r62至r67/\`。

## 1. 工作区与硬约束
- 仓库：https://github.com/ca-yileina/touhou-little-maid-outlands；本地工作树
  \`/home/Gold/Videos/touhou-little-maid-outlands\`；归档根 \`/home/Gold/Pictures/\`。
- 必读：\`AI-HANDOFF.md\` → \`AGENTS.md\` → \`CHANGELOG.md\`。
- 不删 \`TLM-check.edDUUK/\`、\`libs/SauriaLib-3.2.0-outlands-test.jar\`、r31–r67 历史包与 \`.归档-r62至r67/\`。
- JDK 25（\`/home/Gold/Music/tools/jdk-25.0.5.1+2\`）/ class major 69；离线构建使用
  \`TLM_PINNED_LIBS\` + \`TLM_UNIMINED_MAVEN\` + \`--init-script tools/offline-gradle-init.gradle\`。
- 文档必须区分编译 / JUnit / 静态门禁 / 真机证据；未跑真机不得写成真机通过。
- 文档称呼只用「车万女仆」，Outlands 名称与链接使用 \`Outlands\` 与 https://github.com/Project-Outlands/Outlands。
- 真机：\`DISPLAY=:0\`、unset \`MESA_LOADER_DRIVER_OVERRIDE\`、\`Popen(start_new_session=True)\`+\`os.killpg\`、
  先挪 \`New World\` 存档、**严禁 \`pkill -f\`**（也不要让清理脚本的正则匹配到自身 bash 命令行）。
- 交付打包：\`TLM_PACKAGE_REPLACE=1 bash tools/package_local.sh <YYYY-MM-DD-rN> /home/Gold/Pictures <证据目录>\`，
  本机无 PIL/numpy，不宣称像素级量化验证。

=====
EOF

cat > "$handoff_root/交付物清单.txt" <<EOF
TLM 2.0.0 Outlands $revision 交付物（2027-01-02 发布）
工作区根: /home/Gold/Pictures
GitHub 仓库: https://github.com/ca-yileina/touhou-little-maid-outlands
GitHub Release: https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68
本地 git 工作树: /home/Gold/Videos/touhou-little-maid-outlands（$revision 已提交并推送 main，tag v2.0.0-outlands-r68，Release 已同步）
当前源码快照: 02-源码包/$name-src.zip（顶层 工程/ + 根文档 + SHA256SUMS.txt）
安装包: 03-安装包/$name.zip（同名 .zip.sha256；含 mods/、LICENSE.md、上手指南.txt、安装说明.txt、验证/、SHA256SUMS.txt）
交接包: 01-交接包/$name-handoff.zip（同名 .zip.sha256；含本清单、交接文档、验证/、SHA256SUMS.txt）
回退点（均完整保留）:
  - r61：jar dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe（含手办/雕像/凿子与 r53–r61 全部功能，首选回退）
  - r60/r59/r58/r57/r56/r55/r54/r53、r52（78acc1f691e5ef4db0baad6785a3588a5d7341cfe54da1526262da5c51f5c0c1）及更早全部保留；r62–r67 归档至 .归档-r62至r67/

$main_sha  mods/$main_jar
$dep_sha  mods/$dependency

验证：JUnit 303/303（53 类）；verify_all 194/11/2/0（207 脚本，与 r61 基线一致）；
离线 jar test BUILD SUCCESSFUL、class major 69；本轮未跑真机（自检代码 107 题）。
完整说明: 00-AI交接-START-HERE.md；最短入口: 接手路线图-5分钟.md；玩家入口: 上手指南.txt
EOF

cd "$staging"
log=$(mktemp "$staging/package.log.XXXXXX")
for item in "${names[@]}"; do
    (cd "$item" && find . -type f ! -path './SHA256SUMS.txt' -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS.txt)
    zip -q -X -r "$item.zip" "$item"
    unzip -tq "$item.zip" | tee -a "$log"
    mkdir -p checked
    unzip -q "$item.zip" -d checked
    (cd "checked/$item" && sha256sum -c --quiet SHA256SUMS.txt) | tee -a "$log"
    sha256sum "$item.zip" > "$item.zip.sha256"
done

for index in "${!names[@]}"; do
    item=${names[index]}
    folder="$destination/${folders[index]}"
    mv -f -- "$item.zip" "$item.zip.sha256" "$folder/"
    (cd "$folder" && sha256sum -c "$item.zip.sha256") | tee -a "$log"
    printf '%s  %s\n' "$(awk '{print $1}' "$folder/$item.zip.sha256")" "$folder/$item.zip" | tee -a "$log"
    printf '%s\n' "$folder/$item.zip"
done
mv -- "$log" "$evidence/package.log"
