@echo off
where mvn >nul 2>nul || (echo Maven not found. Install Maven and JDK 21 first. & pause & exit /b 1)
call mvn -B clean package
if exist target\MineGame.jar (echo. & echo DONE: target\MineGame.jar) else (echo. & echo BUILD FAILED - copy the red errors and send them)
pause
