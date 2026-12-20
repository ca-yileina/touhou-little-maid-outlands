#!/usr/bin/env bash
# ============================================================================
# build179 真机取证 v2：Xvfb :99 + runClient，按时间轴截图。
# 关键教训（v1 失败）：Outlands/SDL 窗口 WM_NAME 为空，xdotool search --name
# 匹配不到；音效 OpenAL 在沙箱会重试 2×30s，窗口实际约 90s 后才响应点击。
# 故：不依赖窗口名，直接截 root 全屏；首次点击延迟 100s。
# ============================================================================
set -uo pipefail
cd "$(dirname "$BASH_SOURCE")/.."

export JAVA_HOME="${JDK25_HOME:-/opt/jdk25}"
export GRADLE_BIN="${GRADLE_BIN:-/opt/env/gradle-9.8.2/bin/gradle}"
export DISPLAY=:99
export LIBGL_ALWAYS_SOFTWARE=1
export GALLIUM_DRIVER=llvmpipe
export MESA_LOADER_DRIVER_OVERRIDE=llvmpipe
export MESA_GL_VERSION_OVERRIDE=3.3
export MESA_GLSL_VERSION_OVERRIDE=330
export SDL_VIDEO_X11_FORCE_EGL=0
export EGL_PLATFORM=x11
export SDL_AUDIODRIVER=dummy
# OpenAL Soft 空后端：沙箱无声卡时让 OpenAL 初始化成功（音量0），
# 避免 SoundManager$SoundSystemStarterThread.playing() 的 getSources()==null NPE。
export ALSOFT_DRIVERS=null
# build182：挂上项目自带的 AI 真机自检（combat_priority / melee_damage 等 10 个用例）。
# 它由 ServerTickEvent 自动驱动，进世界后搭石头平台、给女仆 setTaskId("attack")、
# 刷僵尸，并把每一步判定写进日志 —— 这是「女仆到底打不打」的直接运行时证据。
export TLM_AI_SELFTEST=1

OUT="/workspace/build185-真机截图"
mkdir -p "$OUT"
LOG="$OUT/runclient.log"
ARGS="--tweakClass net.minecraftforge.fml.common.launcher.FMLTweaker --versionType Outlands --username Developer --accessToken 0 --version 1.12.2 --width 1280 --height 720"

echo "启动 runClient，日志: $LOG"
"$GRADLE_BIN" runClient --offline --console=plain --args="$ARGS" > "$LOG" 2>&1 &
GPID=$!
echo "gradle pid=$GPID"

# 视觉进度日志标记（供事后核验到底走到哪一步）
mark() { echo "[capture] $1 @ $(date +%H:%M:%S)"; }

# 100s：等过 OpenAL 重试 + 主菜单渲染
sleep 100
mark "截标题界面"
import -window root "$OUT/01-标题界面.png" 2>/dev/null || true

# 找到任意可见窗口并激活（不按名字）
WIN=$(xdotool search --onlyvisible 2>/dev/null | tail -1)
echo "可见窗口: ${WIN:-<无>}"
if [[ -n "$WIN" ]]; then xdotool windowactivate "$WIN" 2>/dev/null || true; fi

# 点击"单人游戏"（1280x720, guiScale=2，单人游戏按钮约 x=640 y=295）
mark "点击单人游戏"
xdotool mousemove 640 295 click 1
sleep 8
import -window root "$OUT/02-单人游戏列表.png" 2>/dev/null || true

# 双击第一个世界条目（y≈85）直接进入，double-click 是 Minecraft 世界列表的快捷方式
mark "双击世界条目进入"
xdotool mousemove 480 85 click --repeat 2 --delay 150 1
sleep 3
# 兜底：再点一次 Play Selected World（y≈571, x≈480）
xdotool mousemove 480 571 click 1
# 世界加载 + OpenAL 重试，给 55s
sleep 55
import -window root "$OUT/03-进入世界.png" 2>/dev/null || true

# 再等 20s 让模型/区块稳定
sleep 20
import -window root "$OUT/04-世界稳定.png" 2>/dev/null || true

# AI 自检：10 个用例合计约 1200 tick（≈60s），加 prepare 等待玩家 + 场地搭建，
# 给 150s 跑完，再截图（此时平台上应能看到女仆与僵尸，以及战斗/恐慌行为）。
mark "等待 AI 自检跑完"
sleep 150
import -window root "$OUT/05-自检平台.png" 2>/dev/null || true

mark "截图完成"
ls -la "$OUT"/*.png 2>/dev/null

echo "=== 日志关键行 ==="
grep -iE "mods loaded|entity\(s\) registered|textures-atlas|exception|crash|Unsupported class" "$LOG" | tail -20 || true
echo "=== AI 自检结果 ==="
grep -E "TLM/ai-test" "$LOG" | tail -60 || true

kill $GPID 2>/dev/null
echo DONE
