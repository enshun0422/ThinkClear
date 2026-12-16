@echo off
rem Double-click to open ThinkClear. Needs a compiled bin folder (Eclipse builds it automatically).
rem Uses Eclipse's bundled Java 25 first, then falls back to javaw on PATH.
set "JAVA=%USERPROFILE%\.p2\pool\plugins\org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_25.0.4.v20260826-0822\jre\bin\javaw.exe"
if not exist "%JAVA%" set "JAVA=javaw"
start "" "%JAVA%" -p "%~dp0bin" -m ThinkClear/thinkclear.App
