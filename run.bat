@echo off
setlocal
cd /d "%~dp0"
for /d %%J in ("%~dp0.tools\jdk-21*") do set "JAVA_HOME=%%~fJ"
if not defined JAVA_HOME (
  echo JDK 21 required. Set JAVA_HOME or use the local .tools JDK.
  exit /b 2
)
set "PATH=%JAVA_HOME%\bin;%PATH%"
set "GRADLE_USER_HOME=%~dp0.tools\gradle-user-home"
set "GRADLE_CMD=%~dp0gradlew.bat"
if exist "%~dp0.tools\gradle-8.14.3\bin\gradle.bat" set "GRADLE_CMD=%~dp0.tools\gradle-8.14.3\bin\gradle.bat"
if "%~1"=="build" goto build
if "%~1"=="cli" goto cli
if "%~1"=="gui" goto gui
echo Usage: run.bat gui ^| cli file.txt [options] ^| build
exit /b 2
:build
call "%GRADLE_CMD%" --no-daemon test shadowJar installDist javadoc jacocoTestReport
exit /b %errorlevel%
:gui
if not exist "build\install\text-topic-analyzer\bin\text-topic-analyzer-gui.bat" (
  call "%GRADLE_CMD%" --no-daemon installDist
  if errorlevel 1 exit /b 2
)
call "build\install\text-topic-analyzer\bin\text-topic-analyzer-gui.bat"
exit /b %errorlevel%
:cli
if not exist "build\libs\text-topic-analyzer-1.0.0-all.jar" (
  call "%GRADLE_CMD%" --no-daemon shadowJar
  if errorlevel 1 exit /b 2
)
set "APP_ARGS="
:arguments
shift
if "%~1"=="" goto execute
set "APP_ARGS=%APP_ARGS% "%~1""
goto arguments
:execute
"%JAVA_HOME%\bin\java.exe" -Xmx512m -Dfile.encoding=UTF-8 -jar "build\libs\text-topic-analyzer-1.0.0-all.jar" %APP_ARGS%
exit /b %errorlevel%
