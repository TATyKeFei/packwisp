@echo off
setlocal
cd /d "%~dp0"

if exist build rmdir /s /q build
if exist dist rmdir /s /q dist
mkdir build\classes
mkdir dist

dir /s /b src\main\java\*.java > build\sources.txt
javac --release 8 -encoding UTF-8 -Xlint:-options -d build\classes @build\sources.txt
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
