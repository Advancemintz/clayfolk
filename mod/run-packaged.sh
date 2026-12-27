#!/bin/sh
# Runs the finished jar on a real Fabric server, in Fabric's test mode.
# Build first with: ./gradlew build gametestJar
set -e
cd "$(dirname "$0")"
prop() { sed -n "s/^$1=//p" gradle.properties; }
mc=$(prop minecraft_version); loader=$(prop loader_version); api=$(prop fabric_api_version)
dir=build/run/packaged
rm -rf "$dir/mods" "$dir/world" "$dir/gametestworld"
mkdir -p "$dir/mods" "$dir/.fabric/server"
get() { [ -f "$2" ] || { curl -fsSL -o "$2.part" "$1" && mv "$2.part" "$2"; }; }
python=$(command -v python3 || command -v python)
# Reads the answer to $1 as JSON and prints the expression $2 about it.
json() { curl -fsSL "$1" | "$python" -c "import json, sys; d = json.load(sys.stdin); print($2)" | tr -d '\r'; }
version=$(json https://piston-meta.mojang.com/mc/game/version_manifest_v2.json "next(v['url'] for v in d['versions'] if v['id'] == '$mc')")
server=$(json "$version" "d['downloads']['server']['url']")
get "$server" "$dir/.fabric/server/$mc-server.jar"
get "https://meta.fabricmc.net/v2/versions/loader/$mc/$loader/2.0.1/server/jar" "$dir/launch.jar"
get "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$api/fabric-api-$api.jar" "$dir/fabric-api.jar"
# The normal Fabric API jar leaves out the test module, so add it.
base=https://maven.fabricmc.net/net/fabricmc/fabric-api
test=$(curl -fsSL "$base/fabric-api/$api/fabric-api-$api.pom" | grep -A1 '<artifactId>fabric-gametest-api-v1<' | sed -n 's/.*<version>\(.*\)<.*/\1/p')
get "$base/fabric-gametest-api-v1/$test/fabric-gametest-api-v1-$test.jar" "$dir/gametest-api.jar"
cp "$dir/fabric-api.jar" "$dir/gametest-api.jar" "build/libs/clayfolk-$(prop version).jar" "build/test-libs/clayfolk-$(prop version)-gametest.jar" "$dir/mods/"
cd "$dir"
# No native-access flag, because most players will not set one.
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -Dfabric-api.gametest "$@" -jar launch.jar nogui
