@echo off
chcp 65001 >nul
setlocal EnableExtensions
title 离散制造车间智能排产调度系统 (FJSP-APS) - 一键启动
cd /d "%~dp0"

if not exist "%~dp0start-all.ps1" goto :missing_ps1

if "%~1"=="" (
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-all.ps1" -Profile h2
) else (
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-all.ps1" %*
)
set "EXIT_CODE=%ERRORLEVEL%"

if not "%EXIT_CODE%"=="0" goto :failed

echo.
echo [启动完成] 三端服务均已就绪，浏览器已自动打开 http://localhost:5173
echo 如需停止全部服务，请双击根目录下的「一键停止排产系统.bat」。
echo.
powershell -NoProfile -Command "Start-Sleep -Seconds 3" >nul 2>&1
exit /b 0

:missing_ps1
echo [启动失败] 未找到核心启动脚本: %~dp0start-all.ps1
echo.
pause
exit /b 1

:failed
echo.
echo [启动失败] 排产系统启动过程中发生错误，退出码: %EXIT_CODE%
echo 请查看上方报错信息或已打开的服务控制台窗口日志。
echo.
pause
exit /b %EXIT_CODE%
