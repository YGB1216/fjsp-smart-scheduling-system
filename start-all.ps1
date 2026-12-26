<#
.SYNOPSIS
    一键启动《离散制造车间智能排产调度系统》三端全栈服务 (Python FastAPI + Java Spring Boot + Vue 3 Vite)
.PARAMETER Profile
    Spring Boot 数据库 Profile，默认 h2 (开箱即用 MySQL 兼容模式)；传入 mysql 可直连本地 MySQL 8.0。
.PARAMETER NoBrowser
    传入该开关后不自动打开默认浏览器。
.PARAMETER WaitTimeoutSeconds
    等待三端服务全部就绪的最长秒数，默认 90 秒。
#>
param(
    [ValidateSet("h2", "mysql")]
    [string]$Profile = "h2",
    [switch]$NoBrowser,
    [int]$WaitTimeoutSeconds = 90
)

$ErrorActionPreference = "Stop"

try {
    [Console]::InputEncoding  = New-Object System.Text.UTF8Encoding($false)
    [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
    $OutputEncoding = New-Object System.Text.UTF8Encoding($false)
} catch {}

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$RootEsc = $Root.Replace("'", "''")

function Test-PortListening {
    param([int]$Port)
    $conns = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    return ($null -ne $conns -and @($conns).Count -gt 0)
}

function Test-HttpReady {
    param([string]$Url)
    try {
        $resp = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 2 -ErrorAction Stop
        return ($resp.StatusCode -ge 200 -and $resp.StatusCode -lt 400)
    } catch {
        return $false
    }
}

function Assert-ToolExists {
    param(
        [string]$ToolName,
        [string]$InstallHint
    )
    if (-not (Get-Command $ToolName -ErrorAction SilentlyContinue)) {
        throw "未检测到必需环境 '$ToolName'，请先安装 $InstallHint 并确保已加入系统 PATH。"
    }
}

Write-Host "============================================================" -ForegroundColor Cyan
Write-Host "  离散制造车间智能排产调度系统 (FJSP-APS) 一键启动" -ForegroundColor Cyan
Write-Host "  Database Profile: $Profile" -ForegroundColor Yellow
Write-Host "============================================================" -ForegroundColor Cyan

# Pre-flight runtime checks
Assert-ToolExists -ToolName "python" -InstallHint "Python 3.10+"
Assert-ToolExists -ToolName "java"   -InstallHint "JDK 17+"
Assert-ToolExists -ToolName "npm"    -InstallHint "Node.js 18+"

# 1. Start Python FastAPI Algorithm Service (Port 8000)
if (Test-PortListening -Port 8000) {
    Write-Host "[1/3] 检测到端口 8000 已在监听，跳过重复启动算法微服务。" -ForegroundColor Yellow
} else {
    Write-Host "[1/3] 启动 Python FastAPI 排产算法微服务 (http://127.0.0.1:8000)..." -ForegroundColor Green
    Start-Process powershell -ArgumentList @(
        "-NoProfile",
        "-ExecutionPolicy", "Bypass",
        "-NoExit",
        "-Command",
        "`$Host.UI.RawUI.WindowTitle = 'FJSP-APS 算法服务 (8000)'; Set-Location -LiteralPath '$RootEsc\algorithm-service'; python -m uvicorn app.main:app --host 127.0.0.1 --port 8000"
    ) -WindowStyle Normal
}

# 2. Start Java Spring Boot Backend (Port 8080)
$JarPath = Join-Path $Root "backend\target\fjsp-scheduling-backend-1.0.0.jar"
$JarEsc  = $JarPath.Replace("'", "''")
if (Test-PortListening -Port 8080) {
    Write-Host "[2/3] 检测到端口 8080 已在监听，跳过重复启动业务后端。" -ForegroundColor Yellow
} else {
    if (-not (Test-Path -LiteralPath $JarPath)) {
        Write-Host "未检测到已打包 JAR，正在尝试通过 Maven 编译..." -ForegroundColor Yellow
        $MvnCmd = (Get-Command mvn -ErrorAction SilentlyContinue).Source
        if (-not $MvnCmd) {
            $MvnCmd = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Filter "mvn.cmd" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
        }
        if (-not $MvnCmd) { throw "未找到 Maven，请先安装 Maven 或手动打包 backend/" }
        Push-Location -LiteralPath "$Root\backend"
        try {
            & $MvnCmd clean package -DskipTests
            if ($LASTEXITCODE -ne 0) {
                throw "Maven 打包失败 (退出码: $LASTEXITCODE)"
            }
        } finally {
            Pop-Location
        }
    }

    Write-Host "[2/3] 启动 Java Spring Boot 业务后端 (http://127.0.0.1:8080, profile=$Profile)..." -ForegroundColor Green
    Start-Process powershell -ArgumentList @(
        "-NoProfile",
        "-ExecutionPolicy", "Bypass",
        "-NoExit",
        "-Command",
        "`$Host.UI.RawUI.WindowTitle = 'FJSP-APS 业务后端 (8080)'; Set-Location -LiteralPath '$RootEsc\backend'; java -jar '$JarEsc' --spring.profiles.active=$Profile"
    ) -WindowStyle Normal
}

# 3. Start Vue 3 Frontend (Port 5173)
if (Test-PortListening -Port 5173) {
    Write-Host "[3/3] 检测到端口 5173 已在监听，跳过重复启动前端界面。" -ForegroundColor Yellow
} else {
    $NodeModulesPath = Join-Path $Root "frontend\node_modules"
    if (-not (Test-Path -LiteralPath $NodeModulesPath)) {
        Write-Host "未检测到前端依赖 frontend\node_modules，正在执行 npm install..." -ForegroundColor Yellow
        Push-Location -LiteralPath "$Root\frontend"
        try {
            & npm install
            if ($LASTEXITCODE -ne 0) {
                throw "前端依赖安装失败 (退出码: $LASTEXITCODE)"
            }
        } finally {
            Pop-Location
        }
    }

    Write-Host "[3/3] 启动 Vue 3 + Vite 前端可视化系统 (http://localhost:5173)..." -ForegroundColor Green
    Start-Process powershell -ArgumentList @(
        "-NoProfile",
        "-ExecutionPolicy", "Bypass",
        "-NoExit",
        "-Command",
        "`$Host.UI.RawUI.WindowTitle = 'FJSP-APS 前端界面 (5173)'; Set-Location -LiteralPath '$RootEsc\frontend'; npm run dev"
    ) -WindowStyle Normal
}

Write-Host ""
Write-Host "正在等待三端服务启动就绪 (最多等待 $WaitTimeoutSeconds 秒)..." -ForegroundColor Cyan

$algoReady     = $false
$backendReady  = $false
$frontendReady = $false
$stopwatch     = [System.Diagnostics.Stopwatch]::StartNew()

while ($stopwatch.Elapsed.TotalSeconds -lt $WaitTimeoutSeconds) {
    if (-not $algoReady -and (Test-HttpReady -Url "http://127.0.0.1:8000/health")) {
        $algoReady = $true
        Write-Host ("  [就绪] 算法微服务 (8000) 已响应 ({0:N1}s)" -f $stopwatch.Elapsed.TotalSeconds) -ForegroundColor Green
    }
    if (-not $backendReady -and (Test-HttpReady -Url "http://127.0.0.1:8080/api/health")) {
        $backendReady = $true
        Write-Host ("  [就绪] 业务后端   (8080) 已响应 ({0:N1}s)" -f $stopwatch.Elapsed.TotalSeconds) -ForegroundColor Green
    }
    if (-not $frontendReady -and ((Test-HttpReady -Url "http://localhost:5173") -or (Test-HttpReady -Url "http://127.0.0.1:5173"))) {
        $frontendReady = $true
        Write-Host ("  [就绪] 前端界面   (5173) 已响应 ({0:N1}s)" -f $stopwatch.Elapsed.TotalSeconds) -ForegroundColor Green
    }

    if ($algoReady -and $backendReady -and $frontendReady) {
        break
    }
    Start-Sleep -Seconds 1
}

$stopwatch.Stop()

if (-not ($algoReady -and $backendReady -and $frontendReady)) {
    Write-Host ""
    Write-Host "[错误] 部分服务在 $WaitTimeoutSeconds 秒内未能就绪：" -ForegroundColor Red
    if (-not $algoReady)     { Write-Host "  - 算法微服务 (端口 8000) 未就绪，请检查 [FJSP-APS 算法服务 (8000)] 窗口日志" -ForegroundColor Red }
    if (-not $backendReady)  { Write-Host "  - 业务后端   (端口 8080) 未就绪，请检查 [FJSP-APS 业务后端 (8080)] 窗口日志" -ForegroundColor Red }
    if (-not $frontendReady) { Write-Host "  - 前端界面   (端口 5173) 未就绪，请检查 [FJSP-APS 前端界面 (5173)] 窗口日志" -ForegroundColor Red }
    exit 1
}

Write-Host ""
Write-Host "三端服务已全部就绪！访问地址：" -ForegroundColor Cyan
Write-Host "  前端界面 : http://localhost:5173" -ForegroundColor White
Write-Host "  后端接口 : http://127.0.0.1:8080/api/health" -ForegroundColor White
Write-Host "  算法文档 : http://127.0.0.1:8000/docs" -ForegroundColor White
Write-Host ""
Write-Host "默认演示账号：" -ForegroundColor Yellow
Write-Host "  系统管理员 : admin      / admin123"
Write-Host "  车间排产员 : scheduler  / sched123"
Write-Host "  生产主管   : supervisor / super123"

if (-not $NoBrowser) {
    Write-Host ""
    Write-Host "正在自动打开默认浏览器访问 http://localhost:5173 ..." -ForegroundColor Cyan
    Start-Process "http://localhost:5173"
}

exit 0
