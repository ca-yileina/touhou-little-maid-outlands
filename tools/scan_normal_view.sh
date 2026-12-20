#!/usr/bin/env bash
set -uo pipefail
cd "$(dirname "$BASH_SOURCE")/.."
export JAVA_HOME="${JDK25_HOME:-/opt/env/jdk25}"
export PATH="/opt/env/gradle-9.8.2/bin:$PATH"
unset GRADLE_USER_HOME
export DISPLAY=:99 LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe
export MESA_LOADER_DRIVER_OVERRIDE=llvmpipe MESA_GL_VERSION_OVERRIDE=3.3
export MESA_GLSL_VERSION_OVERRIDE=330 SDL_VIDEO_X11_FORCE_EGL=0 EGL_PLATFORM=x11
export SDL_AUDIODRIVER=dummy ALSOFT_DRIVERS=null
export TLM_SHOWCASE=1 TLM_GUI_USE_SHOWCASE=1
export TLM_SKIN_IDS="the_journey_of_elaina:elaina"
export TLM_NATIVE_RENDER=1 TLM_NATIVE_DIAG=1
NAME="${1:-normal}"
OUT="/workspace/normal-view/$NAME"
mkdir -p "$OUT"
rm -f run/client/screenshots/showcase-*.png
touch run/client/tlm-autoshot.txt
LOG="$OUT/$NAME.log"
ARGS="--tweakClass net.minecraftforge.fml.common.launcher.FMLTweaker --versionType Outlands --username Developer --accessToken 0 --version 1.12.2 --width 1280 --height 720"
gradle runClient --offline --no-daemon --console=plain --args="$ARGS" > "$LOG" 2>&1 &
GPID=$!
for i in $(seq 1 100); do if ! kill -0 $GPID 2>/dev/null; then break; fi; sleep 3; done
kill $GPID 2>/dev/null || true; wait $GPID 2>/dev/null || true
cp run/client/screenshots/showcase-01-maids.png "$OUT/" 2>/dev/null || true
grep "TLM/nativeDiag" "$LOG" | head -1
echo "[$NAME] DONE"
