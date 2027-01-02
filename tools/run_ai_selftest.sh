#!/usr/bin/env bash
# 通用硬件真机 AI 自检（MaidAiSelfTest）启动脚本（r40 起，替代按版本写死的 run_r39_ai.sh）。
# 用法：bash tools/run_ai_selftest.sh [flat|default] [日志路径] [起始序号] [结束序号]（从 0 开始，含两端）
# 行为：硬件 GL（DISPLAY=:0，不设软件渲染变量、去掉外部 MESA_LOADER_DRIVER_OVERRIDE 覆盖），
#       跑完自动关服（TLM_AI_SELFTEST_EXIT=1），不用家具探针，超时用 timeout 收束本进程组。
set -uo pipefail

PROJ="${TLM_PROJ_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
cd "$PROJ" || exit 2

WORLD_TYPE="${1:-${TLM_TEST_WORLD:-flat}}"
LOG="${2:-/tmp/tlm-ai-selftest-${WORLD_TYPE}.log}"
TEST_START="${3:-${TLM_TEST_START:-}}"
TEST_END="${4:-${TLM_TEST_END:-}}"
CASE_COUNT=$(sed -nE 's/^[[:space:]]*private static final int CASE_COUNT = ([1-9][0-9]*);$/\1/p' \
    src/main/java/com/github/tartaricacid/touhoulittlemaid/runtime/MaidAiSelfTest.java)
if [ "$#" -gt 4 ] || [[ ! "$WORLD_TYPE" =~ ^(flat|default)$ || ! "$CASE_COUNT" =~ ^[1-9][0-9]*$ \
        || ! "${TEST_START:-0}" =~ ^[0-9]{1,9}$ || ! "${TEST_END:-0}" =~ ^[0-9]{1,9}$ ]]; then
    printf '用法：bash tools/run_ai_selftest.sh [flat|default] [日志路径] [起始序号] [结束序号]\n' >&2
    exit 2
fi
first=$((10#${TEST_START:-0}))
last=$((10#${TEST_END:-$((CASE_COUNT - 1))}))
if ((first > last || last >= CASE_COUNT)); then
    printf '无效用例范围：%s..%s（合法范围 0..%s）\n' "$first" "$last" "$((CASE_COUNT - 1))" >&2
    exit 2
fi
expected=$((last - first + 1))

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
export TLM_TEST_START="$first" TLM_TEST_END="$last"

mkdir -p run/client/mods run/client/saves "$(dirname "$LOG")" || exit 2
exec 9>run/client/tlm-ai-selftest.lock || exit 2
if ! flock -n 9 || [ -e run/client/tlm-autoshot.txt ] || [ -L run/client/tlm-autoshot.txt ]; then
    printf '测试客户端正在使用，或已有取证标记；未启动自检。\n' >&2
    exit 2
fi
save=$(mktemp -d run/client/saves/tlm-ai-selftest.XXXXXXXX) || exit 2
export TLM_AI_SELFTEST_SAVE="${save##*/}"
# 确保 dev run 的 mods 里有硬前置 SauriaLib（没有则从 libs/ 复制）
if [ ! -f run/client/mods/SauriaLib-3.2.0-outlands-test.jar ]; then
    cp libs/SauriaLib-3.2.0-outlands-test.jar run/client/mods/ || exit 2
fi
if ! (set -o noclobber; printf 'ai-selftest\n' > run/client/tlm-autoshot.txt); then exit 2; fi
trap 'rm -f run/client/tlm-autoshot.txt' EXIT

ARGS="--tweakClass net.minecraftforge.fml.common.launcher.FMLTweaker --versionType Outlands --username TLMPort --accessToken 0 --version 1.12.2 --width 1280 --height 720"

printf '启动客户端自检（world=%s，范围=%s..%s），日志：%s\n' "$WORLD_TYPE" "$first" "$last" "$LOG"
timeout --kill-after=15s "${TLM_SELFTEST_TIMEOUT:-420}s" \
    "$GRADLE_BIN" runClient --offline --no-daemon --console=plain \
    --init-script tools/offline-gradle-init.gradle --args="$ARGS" > "$LOG" 2>&1
RC=$?

grep -E "GL info|RESULT |\[TLM/ai-test\] case .* (PASS|FAIL)" "$LOG" || true
if [ "$RC" -ne 0 ]; then exit "$RC"; fi
mapfile -t results < <(grep -F '[TLM/ai-test] RESULT ' "$LOG")
passed=$(grep -Ec '\[TLM/ai-test\] case .* PASS$' "$LOG")
failed=$(grep -Ec '\[TLM/ai-test\] case .* FAIL$' "$LOG")
if ((${#results[@]} != 1 || passed != expected || failed != 0)) \
        || [[ "${results[0]:-}" != *"[TLM/ai-test] RESULT $expected/$expected passed, 0 failed" ]]; then
    printf '自检未全部通过或没有结果：%s\n' "$LOG" >&2
    exit 1
fi
