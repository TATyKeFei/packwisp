#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"

rm -rf build/classes dist
mkdir -p build/classes dist

SOURCES=$(find src/main/java -name '*.java' -print)
if [ -z "$SOURCES" ]; then
  echo "没有找到 Java 源文件" >&2
  exit 1
fi

javac --release 8 -encoding UTF-8 -Xlint:-options -d build/classes $SOURCES

if [ -d src/main/resources ]; then
  cp -R src/main/resources/. build/classes/ 2>/dev/null || true
fi

cat > build/MANIFEST.MF <<'EOF'
Manifest-Version: 1.0
Main-Class: icu.tatyrealms.tatykefei.packwisp.Main
EOF

jar cfm dist/packwisp.jar build/MANIFEST.MF -C build/classes .

echo "已生成 dist/packwisp.jar"
echo "运行: java -jar dist/packwisp.jar --help"
