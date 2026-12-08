#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."

rm -rf build/classes dist
mkdir -p build/classes dist

SOURCES=$(find src/main/java -name '*.java' -print)
if [ -z "$SOURCES" ]; then
  echo "没有找到 Java 源文件" >&2
  exit 1
fi

# JDK 8 的 javac 没有 --release 参数, 9+ 用 --release 将 API 与字节码一起锁定到 Java 8
if javac -version 2>&1 | grep -Eq '(^| )javac (1\.8|8)\.'; then
  JAVAC_RELEASE="-source 8 -target 8"
else
  JAVAC_RELEASE="--release 8"
fi

# shellcheck disable=SC2086
javac $JAVAC_RELEASE -encoding UTF-8 -Xlint:-options -d build/classes $SOURCES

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
