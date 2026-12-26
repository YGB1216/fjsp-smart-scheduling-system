@echo off
chcp 65001 >nul
setlocal EnableExtensions
title 离散制造车间智能排产调度系统 (FJSP-APS) - 一键停止
cd /d "%~dp0"

echo ============================================================
echo   离散制造车间智能排产调度系统 (FJSP-APS) 一键停止
echo   即将安全关闭占用 8000 / 8080 / 5173 端口的服务进程...
echo ============================================================
echo.

powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='SilentlyContinue'; try { [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false) } catch {}; $ports = @(8000, 8080, 5173); $allProcs = @{}; foreach ($w in (Get-CimInstance Win32_Process)) { $allProcs[[int]$w.ProcessId] = $w }; $selfChain = New-Object 'System.Collections.Generic.HashSet[int]'; $cur = $PID; while ($cur -and $allProcs.ContainsKey($cur) -and $selfChain.Add($cur)) { $cur = [int]$allProcs[$cur].ParentProcessId }; $targets = New-Object 'System.Collections.Generic.HashSet[int]'; $foundAny = $false; foreach ($port in $ports) { $conns = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue; $pids = @($conns | Select-Object -ExpandProperty OwningProcess -Unique); if ($pids.Count -eq 0) { Write-Host ('[端口 ' + $port + '] 未检测到运行中的服务') -ForegroundColor DarkGray; continue }; foreach ($p in $pids) { $pInt = [int]$p; if ($pInt -le 4 -or $selfChain.Contains($pInt)) { continue }; $foundAny = $true; $pName = if ($allProcs.ContainsKey($pInt)) { $allProcs[$pInt].Name } else { 'unknown' }; $killPid = $pInt; $probe = $pInt; for ($d = 0; $d -lt 5; $d++) { if (-not $allProcs.ContainsKey($probe)) { break }; $parentPid = [int]$allProcs[$probe].ParentProcessId; if ($parentPid -le 4 -or $selfChain.Contains($parentPid) -or -not $allProcs.ContainsKey($parentPid)) { break }; $parentProc = $allProcs[$parentPid]; $cmd = [string]$parentProc.CommandLine; if ($parentProc.Name -ieq 'powershell.exe' -and ($cmd -like '*FJSP-APS*' -or $cmd -like '*uvicorn app.main:app*' -or $cmd -like '*fjsp-scheduling-backend*')) { $killPid = $parentPid; break }; $probe = $parentPid }; if ($targets.Add($killPid)) { Write-Host ('[停止] 端口 ' + $port + ' -> 终止进程树 PID=' + $killPid + ' (监听进程: ' + $pName + ' PID=' + $pInt + ')') -ForegroundColor Yellow; & taskkill /F /T /PID $killPid | Out-Null } } }; foreach ($w in $allProcs.Values) { $wPid = [int]$w.ProcessId; if ($wPid -le 4 -or $selfChain.Contains($wPid) -or $targets.Contains($wPid)) { continue }; if ($w.Name -ieq 'powershell.exe' -and ([string]$w.CommandLine) -like '*FJSP-APS *') { $foundAny = $true; $null = $targets.Add($wPid); Write-Host ('[清理] 关闭残留服务窗口 PID=' + $wPid) -ForegroundColor Yellow; & taskkill /F /T /PID $wPid | Out-Null } }; Start-Sleep -Milliseconds 800; $stillBusy = @(); foreach ($port in $ports) { $rem = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue; if ($rem) { $stillBusy += $port } }; Write-Host ''; if ($stillBusy.Count -gt 0) { Write-Host ('[警告] 以下端口仍被占用: ' + ($stillBusy -join ', ') + '，请尝试以管理员身份运行或手动检查。') -ForegroundColor Red; exit 1 }; if ($foundAny) { Write-Host '[完成] 排产系统三端服务已全部安全关闭，端口 8000 / 8080 / 5173 已释放。' -ForegroundColor Green } else { Write-Host '[完成] 当前没有运行中的排产系统服务 (端口 8000 / 8080 / 5173 均空闲)。' -ForegroundColor Green }; exit 0"
set "EXIT_CODE=%ERRORLEVEL%"

echo.
if /i not "%~1"=="--no-pause" (
    pause
)
exit /b %EXIT_CODE%
