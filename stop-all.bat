@echo off
rem Double-click to stop the backend and the frontend. Ollama is left running.
cd /d "%~dp0"
"C:\Program Files\Git\bin\bash.exe" -c "cd microservices && bash scripts/stop-local.sh"
taskkill /FI "WINDOWTITLE eq Frontend*" /T /F >nul 2>&1
echo Stopped.
pause
