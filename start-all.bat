@echo off
rem Double-click this file. It starts: Ollama (if not running) and the backend (9 apps).
rem The frontend is started by you in VS Code: npm run dev
rem First run or after code changes: start-all.bat rebuild   (builds the backend jars again)
title Cinema - start all
set JAVA_HOME=C:\Users\bluescopetech.naren\.jdks\ms-21.0.12.1
set PATH=%JAVA_HOME%\bin;%PATH%
cd /d "%~dp0"

echo [1/4] Ollama
curl -s -o nul -f http://localhost:11434/api/tags
if errorlevel 1 (
  echo Ollama is not running. Starting it...
  start "Ollama" /min ollama serve
  timeout /t 5 /nobreak >nul
) else (
  echo Ollama is already running.
)

echo [2/4] Backend build
set NEED_BUILD=0
if /i "%~1"=="rebuild" set NEED_BUILD=1
if not exist "microservices\ai-service\target\ai-service-0.0.1-SNAPSHOT.jar" set NEED_BUILD=1
if "%NEED_BUILD%"=="1" (
  echo Building the backend. This takes a few minutes...
  pushd microservices
  call mvn -q package -DskipTests
  if errorlevel 1 (
    echo BUILD FAILED. Read the error above.
    popd
    pause
    exit /b 1
  )
  popd
) else (
  echo Jars found, skipping the build. Use: start-all.bat rebuild
)

echo [3/4] Backend
start "Backend" "C:\Program Files\Git\bin\bash.exe" -c "cd microservices && bash scripts/run-local.sh; exec bash"
echo [4/4] Waiting for the backend. About 2 to 3 minutes...
:wait
curl -s -o nul -f http://localhost:8080/api/v1/movies
if not errorlevel 1 goto ready
timeout /t 5 /nobreak >nul
goto wait
:ready
echo Backend is ready. Now start the frontend in VS Code: npm run dev, then open http://localhost:5173
echo Use stop-all.bat to stop the backend.
pause
