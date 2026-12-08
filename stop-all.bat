@echo off
rem Double-click to stop the backend. Ollama is left running. Stop the frontend in VS Code with Ctrl+C.
cd /d "%~dp0"
"C:\Program Files\Git\bin\bash.exe" -c "cd microservices && bash scripts/stop-local.sh"
echo Stopped.
pause
