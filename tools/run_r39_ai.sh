#!/usr/bin/env bash
# r39 真机 AI 自检（FD750 硬件渲染，DISPLAY=:0），复用 r38 成功参数。
# 验证战斗回归修复：case 54 ranged_sword_falls_back_to_melee + case 53 空手不攻击。
set -uo pipefail

PROJ=/home/Gold/Pictures/02-源码包/TLM-2.0.0-outlands-2026-12-15-r7-src/工程
cd "$PROJ"

export JAVA_HOME=/home/Gold/Music/tools/jdk-25.0.5.1+2
export PATH=$JAVA_HOME/bin:$PATH
export GRADLE_BIN=/home/Gold/.gradle/wrapper/dists/gradle-9.9.2-bin/cb7omuct70ooawtutvwv54t0p/gradle-9.9.2/bin/gradle
export TLM_PINNED_LIBS=/home/Gold/Pictures/TLM-check.edDUUK/pinned-libs
export DISPLAY=:0
export TLM_AI_SELFTEST=1
export TLM_TEST_WORLD=flat
export TLM_FURNITURE_PROBE=1
export TLM_AI_SELFTEST_EXIT=1
export ALSOFT_DRIVERS=null
export SDL_AUDIODRIVER=dummy

OUT=/tmp/r39-ai
mkdir -p "$OUT"
LOG="$OUT/r39-ai-client.log"
# 标志文件（AutoShot 启用）
printf 'hi' > run/client/tlm-autoshot.txt

ARGS="--tweakClass net.minecraftforge.fml.common.launcher.FMLTweaker --versionType Outlands --username TLMPort --accessToken 0 --version 1.12.2 --width 1280 --height 720"

echo "启动 runClient，日志: $LOG"
"$GRADLE_BIN" runClient --offline --no-daemon --console=plain --init-script tools/offline-gradle-init.gradle --args="$ARGS" > "$LOG" 2>&1 &
echo $! > "$OUT/gradle.pid"
echo "gradle pid=$(cat "$OUT/gradle.pid")"
