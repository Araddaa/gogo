@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "GOGO_EXIT_CODE=1"
set "GOGO_MAVEN="
set "GOGO_JAVA_VERSION="
set "GOGO_JAVA_MAJOR="
set "GOGO_PUSHED="
if not defined GOGO_BIND_HOST set "GOGO_BIND_HOST=192.168.35.10"
title GOGO server - %GOGO_BIND_HOST%:8080

rem Always run from this project's directory, even when launched elsewhere.
pushd "%~dp0"
if errorlevel 1 goto finish
set "GOGO_PUSHED=1"

rem Install whatever is missing (portable JDK/Maven, .env, local SLM). See tools\setup-env.ps1.
rem Set GOGO_SKIP_SETUP=1 to skip this step.
if defined GOGO_SKIP_SETUP goto check_java_home
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\setup-env.ps1"
if errorlevel 1 goto finish
if exist ".tools\env.cmd" call ".tools\env.cmd"

:check_java_home

if not defined JAVA_HOME goto check_java
if not exist "%JAVA_HOME%\bin\javac.exe" goto java_missing
set "PATH=%JAVA_HOME%\bin;%PATH%"

:check_java
where java.exe >nul 2>&1
if errorlevel 1 goto java_missing
where javac.exe >nul 2>&1
if errorlevel 1 goto java_missing
for /f "tokens=2" %%V in ('javac -version 2^>^&1') do set "GOGO_JAVA_VERSION=%%V"
for /f "tokens=1 delims=." %%V in ("%GOGO_JAVA_VERSION%") do set "GOGO_JAVA_MAJOR=%%V"
if not defined GOGO_JAVA_MAJOR goto java_missing
echo(%GOGO_JAVA_MAJOR%| findstr /r "^[0-9][0-9]*$" >nul
if errorlevel 1 goto java_missing
if %GOGO_JAVA_MAJOR% LSS 17 goto java_missing

rem Prefer configured Maven, then PATH, then IntelliJ's bundled Maven, then the project's Maven Wrapper.
if defined MAVEN_HOME if exist "%MAVEN_HOME%\bin\mvn.cmd" set "GOGO_MAVEN=%MAVEN_HOME%\bin\mvn.cmd"
if not defined GOGO_MAVEN if defined M2_HOME if exist "%M2_HOME%\bin\mvn.cmd" set "GOGO_MAVEN=%M2_HOME%\bin\mvn.cmd"
if not defined GOGO_MAVEN for /f "delims=" %%M in ('where mvn.cmd 2^>nul') do if not defined GOGO_MAVEN set "GOGO_MAVEN=%%M"
if not defined GOGO_MAVEN for /f "delims=" %%D in ('dir /b /ad /o-n "%ProgramFiles%\JetBrains\IntelliJ IDEA *" 2^>nul') do if not defined GOGO_MAVEN if exist "%ProgramFiles%\JetBrains\%%D\plugins\maven-plugin\lib\maven3\bin\mvn.cmd" set "GOGO_MAVEN=%ProgramFiles%\JetBrains\%%D\plugins\maven-plugin\lib\maven3\bin\mvn.cmd"
if not defined GOGO_MAVEN if exist "%~dp0mvnw.cmd" set "GOGO_MAVEN=%~dp0mvnw.cmd"
if not defined GOGO_MAVEN goto maven_missing

if defined GOGO_DB_URL goto start_server
if defined GOGO_ENV_FILE goto check_custom_env
if exist ".env" goto start_server
goto config_missing

:check_custom_env
if exist "%GOGO_ENV_FILE%" goto start_server
goto config_missing

:start_server
echo.
echo ==================================================
echo  GOGO server
echo  URL  : http://%GOGO_BIND_HOST%:8080/gogo/
echo  Bind : %GOGO_BIND_HOST%
echo  Stop : Ctrl+C, then Y if Windows asks to terminate
echo  Enter: rebuild [compile] and restart the server
echo ==================================================
echo  JDK  : %GOGO_JAVA_VERSION%
echo  Maven: "%GOGO_MAVEN%"
echo.
echo Starting the server. The first run may download dependencies.
echo Wait for "Started ServerConnector" before opening the URL.
echo.
rem Enter: stop, rebuild (compile) and restart the server. See tools\run-server.ps1.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\run-server.ps1" -Maven "%GOGO_MAVEN%" -BindHost "%GOGO_BIND_HOST%" -Port 8080
set "GOGO_EXIT_CODE=%ERRORLEVEL%"
goto finish

:java_missing
echo [ERROR] JDK 17 or newer is required.
echo Install a JDK and set JAVA_HOME to its installation directory.
goto finish

:maven_missing
echo [ERROR] Maven was not found.
echo Install Maven 3.9+ and add its bin directory to PATH,
echo or set MAVEN_HOME to your Maven installation directory.
goto finish

:config_missing
echo [ERROR] Database configuration was not found.
echo Copy .env.example to .env and enter your database settings.
echo You can also use GOGO_ENV_FILE or GOGO_DB_URL environment variables.
goto finish

:finish
if defined GOGO_PUSHED popd
if "%GOGO_EXIT_CODE%"=="0" goto exit_script
if "%GOGO_EXIT_CODE%"=="130" goto exit_script
if "%GOGO_EXIT_CODE%"=="-1073741510" goto exit_script
echo.
echo Server startup failed. Check the message above.
if not defined GOGO_NO_PAUSE pause

:exit_script
endlocal & exit /b %GOGO_EXIT_CODE%
