@echo off
setlocal
cd /d "%~dp0.." || exit /b 1

if exist build rmdir /s /q build
if exist dist rmdir /s /q dist
mkdir build\classes
mkdir dist

dir /s /b src\main\java\*.java > build\sources.txt

rem JDK 8 的 javac 没有 --release 参数, 9+ 用 --release 将 API 与字节码一起锁定到 Java 8
set JAVAC_RELEASE=--release 8
for /f "tokens=2" %%v in ('javac -version 2^>^&1') do (
  echo %%v | findstr /r "^1\.8\." >nul
  if not errorlevel 1 set JAVAC_RELEASE=-source 8 -target 8
)
javac %JAVAC_RELEASE% -encoding UTF-8 -Xlint:-options -d build\classes @build\sources.txt
if errorlevel 1 exit /b 1

if exist src\main\resources (
  xcopy /e /i /y src\main\resources build\classes >nul
)

> build\MANIFEST.MF echo Manifest-Version: 1.0
>> build\MANIFEST.MF echo Main-Class: icu.tatyrealms.tatykefei.packwisp.Main

jar cfm dist\packwisp.jar build\MANIFEST.MF -C build\classes .
if errorlevel 1 exit /b 1

echo 已生成 dist\packwisp.jar
echo 运行: java -jar dist\packwisp.jar --help
