@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0"

rem Prefer the Android toolchain supplied by the caller. Reuse the local EcoCheck
rem toolchain if available without copying its SDK, caches or private keys.
set "ECO_TOOLS=%~dp0..\NTU_EcoCheck\.gradle\ecotools"
if not defined JAVA_HOME if exist "%ECO_TOOLS%\jdk\bin\java.exe" set "JAVA_HOME=%ECO_TOOLS%\jdk"
if not defined ANDROID_HOME if not defined ANDROID_SDK_ROOT if exist "%ECO_TOOLS%\sdk\platforms" set "ANDROID_HOME=%ECO_TOOLS%\sdk"
if not defined GRADLE_USER_HOME if exist "%ECO_TOOLS%\gradle\caches" set "GRADLE_USER_HOME=%ECO_TOOLS%\gradle"
if not "%~1"=="" goto custom

call gradlew.bat --max-workers 4 :app:testDebugUnitTest :app:lintDebug :app:assemblePreview :app:assembleRelease
if errorlevel 1 exit /b 1
echo.
echo Preview  app\build\outputs\apk\preview\app-preview.apk
echo Release  app\build\outputs\apk\release\app-release-unsigned.apk
exit /b 0

:custom
call gradlew.bat --max-workers 4 %*
exit /b %errorlevel%
