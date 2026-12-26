#!/usr/bin/env bash
# 通用硬件真机 AI 自检（MaidAiSelfTest）启动脚本（r40 起，替代按版本写死的 run_r39_ai.sh）。
# 用法：bash tools/run_ai_selftest.sh [flat|default] [日志路径] [起始case序号(可选)]
# 行为：硬件 GL（DISPLAY=:0，不设软件渲染变量、去掉外部 MESA_LOADER_DRIVER_OVERRIDE 覆盖），
#       跑完自动关服（TLM_AI_SELFTEST_EXIT=1），不用家具探针，超时用 timeout 收束本进程组。
set -uo pipefail

PROJ="${TLM_PROJ_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
cd "$PROJ"

WORLD_TYPE="${1:-${TLM_TEST_WORLD:-flat}}"
LOG="${2:-/tmp/tlm-ai-selftest-${WORLD_TYPE}.log}"
TEST_START="${3:-${TLM_TEST_START:-}}"

export JAVA_HOME="${JAVA_HOME:-/home/Gold/Music/tools/jdk-25.0.5.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
export GRADLE_BIN="${GRADLE_BIN:-/home/Gold/.gradle/wrapper/dists/gradle-9.9.2-bin/cb7omuct70ooawtutvwv54t0p/gradle-9.9.2/bin/gradle}"
export TLM_PINNED_LIBS="${TLM_PINNED_LIBS:-/home/Gold/Pictures/TLM-check.edDUUK/pinned-libs}"
export TLM_UNIMINED_MAVEN="${TLM_UNIMINED_MAVEN:-/home/Gold/.gradle/caches/unimined/maven}"
export DISPLAY="${DISPLAY:-:0}"
export TLM_AI_SELFTEST=1
export TLM_TEST_WORLD="$WORLD_TYPE"
export TLM_AI_SELFTEST_EXIT=1
export ALSOFT_DRIVERS=null
export SDL_AUDIODRIVER=dummy
unset TLM_FURNITURE_PROBE TLM_FURNITURE_ONLY MESA_LOADER_DRIVER_OVERRIDE LIBGL_ALWAYS_SOFTWARE GALLIUM_DRIVER
if [ -n "$TEST_START" ]; then export TLM_TEST_START="$TEST_START"; else unset TLM_TEST_START; fi

mkdir -p run/client/mods "$(dirname "$LOG")"
# 确保 dev run 的 mods 里有硬前置 SauriaLib（没有则从 libs/ 复制）
if [ ! -f run/client/mods/SauriaLib-3.2.0-outlands-test.jar ]; then
    cp libs/SauriaLib-3.2.0-outlands-test.jar run/client/mods/
fi
printf 'ai-selftest\n' > run/client/tlm-autoshot.txt
trap 'rm -f run/client/tlm-autoshot.txt' EXIT

# AutoShot 固定新建名为 "New World" 的世界；挪走旧同名存档保证 flat/default 类型真正生效
BACKUP_NOTE=""
if [ -d "run/client/saves/New World" ]; then
    BACKUP_DIR="/tmp/tlm-selftest-save-backup-$(date +%s)"
    mkdir -p "$BACKUP_DIR"
    mv "run/client/saves/New World" "$BACKUP_DIR/"
    BACKUP_NOTE="旧 New World 存档已备份到 $BACKUP_DIR"
fi

ARGS="--tweakClass net.minecraftforge.fml.common.launcher.FMLTweaker --versionType Outlands --username TLMPort --accessToken 0 --version 1.12.2 --width 1280 --height 720"

echo "启动硬件自检（world=$WORLD_TYPE），日志：$LOG"
echo "$BACKUP_NOTE"
timeout --kill-after=15s "${TLM_SELFTEST_TIMEOUT:-420}s" \
    "$GRADLE_BIN" runClient --offline --no-daemon --console=plain \
    --init-script tools/offline-gradle-init.gradle --args="$ARGS" > "$LOG" 2>&1
RC=$?

grep -E "GL info|RESULT |\[TLM/ai-test\] case .* (PASS|FAIL)" "$LOG" || true
exit $RC
