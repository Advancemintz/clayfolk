#!/bin/bash
# Runs one play test on a machine with no screen, such as a cloud container, and says how it went.
#
#   mod/tools/play-headless.sh UnderClientTest
#
# It needs xvfb, mesa (llvmpipe) and libegl1. The game asks for a kind of window that plain GLX under Xvfb does
# not have, so SDL is told to use EGL. Sound and the game's own art are not needed: if they cannot be
# downloaded, see "Play tests with no screen" in docs/TESTING.md.
# The log goes to $CLAYFOLK_LOGS, or to build/ if that is not set. Pictures go to build/run/clientGameTest/screenshots.
set -u
cd "$(dirname "$0")/.."
logs=${CLAYFOLK_LOGS:-$PWD/build}
mkdir -p "$logs" "${XDG_RUNTIME_DIR:=$logs/xdg}"
export XDG_RUNTIME_DIR LIBGL_ALWAYS_SOFTWARE=1 SDL_VIDEO_FORCE_EGL=1
CLAYFOLK_ONLY=$1 timeout "${CLAYFOLK_TIMEOUT:-1700}" xvfb-run -a -s "-screen 0 1920x1080x24 +extension GLX +render -noreset" \
    ./gradlew runClientGameTest ${CLAYFOLK_GRADLE:--x downloadAssets} > "$logs/play-$1.log" 2>&1
code=$?
echo "exit $code, log in $logs/play-$1.log"
grep 'client test\|AssertionError\|BUILD\|error:' "$logs/play-$1.log" | grep -v ALSA | cut -c1-400 | tail -30
exit $code
