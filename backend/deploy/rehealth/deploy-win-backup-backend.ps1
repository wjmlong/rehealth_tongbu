[CmdletBinding()]
param(
    [switch]$SkipBuild,
    [switch]$SkipQaSeed,
    [string]$TunnelKeyPath = '',
    [string]$TunnelDest = 'root@47.80.30.228',
    [string]$ModelArtifactsSource = ''
)

$ErrorActionPreference = 'Stop'

$scriptDir = $PSScriptRoot
$repoRoot = (Resolve-Path (Join-Path $scriptDir '..\..\..')).Path
$workspaceParent = Split-Path -Parent $repoRoot
$envFile = Join-Path $scriptDir '.env'

Write-Output '============================================================'
Write-Output '  ReHealth Windows Backup Backend - One-Click Deployment'
Write-Output '============================================================'

# 1. Bootstrap .env and 17 secrets
Write-Output ''
Write-Output '[1/6] Bootstrapping .env and secrets...'
& (Join-Path $scriptDir 'bootstrap-win-env.ps1')

# 2. Start Docker 4 core infra containers
Write-Output ''
Write-Output '[2/6] Starting Docker infrastructure (software-db, hardware-db, redis, kafka, kafka-init)...'
& docker compose `
    --env-file $envFile `
    -f (Join-Path $scriptDir 'docker-compose.yml') `
    -f (Join-Path $scriptDir 'docker-compose.local-infra.yml') `
    --profile development `
    up -d software-db hardware-db redis kafka kafka-init
if ($LASTEXITCODE -ne 0) {
    throw 'docker compose up failed. Verify Docker Desktop is running with WSL2.'
}

# 3. Initialize MySQL schema, QA seeds & migrations
Write-Output ''
Write-Output '[3/6] Initializing MySQL & verifying TimescaleDB...'
if ($SkipQaSeed) {
    & (Join-Path $scriptDir 'init-win-databases.ps1') -SkipQaSeed
} else {
    & (Join-Path $scriptDir 'init-win-databases.ps1')
}

# 4. Sync CatBoost model artifacts if available
Write-Output ''
Write-Output '[4/6] Checking model artifacts...'
$artifactSource = $ModelArtifactsSource
if ([string]::IsNullOrWhiteSpace($artifactSource)) {
    $siblingWebsiteModels = Join-Path $workspaceParent 'RehealthCore_website\backend\models'
    if (Test-Path -LiteralPath $siblingWebsiteModels -PathType Container) {
        $artifactSource = $siblingWebsiteModels
    }
}
$pythonCandidates = @(
    $env:REHEALTH_PYTHON_BIN,
    (Join-Path $repoRoot 'model-service\.venv\Scripts\python.exe'),
    (Join-Path $workspaceParent '.local\model\Scripts\python.exe')
)
$pathPy = Get-Command python -ErrorAction SilentlyContinue
if ($null -ne $pathPy) { $pythonCandidates += $pathPy.Source }
$pythonBin = $pythonCandidates | Where-Object { $_ -and (Test-Path -LiteralPath $_ -PathType Leaf) } | Select-Object -First 1

if (-not [string]::IsNullOrWhiteSpace($artifactSource) -and $null -ne $pythonBin) {
    $syncScript = Join-Path $repoRoot 'model-service\scripts\sync_local_artifacts.py'
    if (Test-Path -LiteralPath $syncScript -PathType Leaf) {
        & $pythonBin $syncScript --source $artifactSource
        if ($LASTEXITCODE -ne 0) { throw 'Model artifact sync failed.' }
    }
} else {
    Write-Output '[INFO] Skipping model artifact sync (pass -ModelArtifactsSource <dir> if model-service/models is empty).'
}

# 5. Build latest Java JARs (unless -SkipBuild)
Write-Output ''
Write-Output '[5/6] Building backend JARs...'
$jeecgJar = Join-Path $repoRoot 'backend\jeecg-boot\jeecg-server-cloud\jeecg-system-cloud-start\target\jeecg-system-cloud-start-3.9.2.jar'
$deviceJar = Join-Path $repoRoot 'backend\device-service\target\device-service.jar'

if ($SkipBuild -and (Test-Path -LiteralPath $jeecgJar) -and (Test-Path -LiteralPath $deviceJar)) {
    Write-Output '[SKIP] -SkipBuild specified and both JARs exist.'
} else {
    $localMvn = Get-ChildItem -Path (Join-Path $workspaceParent '.local') -Directory -Filter 'apache-maven-*' -ErrorAction SilentlyContinue |
        ForEach-Object { Join-Path $_.FullName 'bin\mvn.cmd' } |
        Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } |
        Select-Object -First 1
    $mvnBin = if ($localMvn) { $localMvn } else { (Get-Command mvn -ErrorAction Stop).Source }
    $localM2 = Join-Path $workspaceParent '.local\m2'
    $mvnExtra = if (Test-Path -LiteralPath $localM2 -PathType Container) { @("-Dmaven.repo.local=$localM2") } else { @() }

    Write-Output 'Installing contracts/telemetry...'
    & $mvnBin -B -ntp @mvnExtra -f (Join-Path $repoRoot 'backend\contracts\telemetry\pom.xml') install -DskipTests
    if ($LASTEXITCODE -ne 0) { throw 'Maven contracts/telemetry install failed.' }

    Write-Output 'Packaging device-service...'
    & $mvnBin -B -ntp @mvnExtra -f (Join-Path $repoRoot 'backend\device-service\pom.xml') package -DskipTests
    if ($LASTEXITCODE -ne 0) { throw 'Maven device-service package failed.' }

    Write-Output 'Packaging jeecg-system-cloud-start...'
    & $mvnBin -B -ntp @mvnExtra -f (Join-Path $repoRoot 'backend\jeecg-boot\pom.xml') package -pl jeecg-server-cloud/jeecg-system-cloud-start -am -DskipTests
    if ($LASTEXITCODE -ne 0) { throw 'Maven jeecg-system-cloud-start package failed.' }
}

# 6. Start 4 native services & verify local health
Write-Output ''
Write-Output '[6/6] Starting model-service(8000), pias(8010), jeecg(8080), device-service(8091)...'
& (Join-Path $scriptDir 'start-local-apps.ps1')

Write-Output ''
Write-Output 'Waiting for local health endpoints (up to 60s)...'
$checks = @(
    @{ Name = 'model-service'; Url = 'http://127.0.0.1:8000/health' },
    @{ Name = 'pias'; Url = 'http://127.0.0.1:8010/health' },
    @{ Name = 'jeecg-boot'; Url = 'http://127.0.0.1:8080/jeecg-boot/rehealth/mobile/health' },
    @{ Name = 'device-service'; Url = 'http://127.0.0.1:8091/actuator/health' }
)

$deadline = (Get-Date).AddSeconds(60)
$pending = New-Object System.Collections.Generic.HashSet[string]
foreach ($c in $checks) { [void]$pending.Add($c.Name) }

while ($pending.Count -gt 0 -and (Get-Date) -lt $deadline) {
    foreach ($c in $checks) {
        if (-not $pending.Contains($c.Name)) { continue }
        try {
            $resp = Invoke-WebRequest -Uri $c.Url -UseBasicParsing -TimeoutSec 3 -ErrorAction Stop
            if ($resp.StatusCode -ge 200 -and $resp.StatusCode -lt 300) {
                Write-Output "[HEALTHY] $($c.Name) -> HTTP $($resp.StatusCode) ($($c.Url))"
                [void]$pending.Remove($c.Name)
            }
        } catch {
            # Still booting
        }
    }
    if ($pending.Count -gt 0) { Start-Sleep -Seconds 3 }
}

if ($pending.Count -gt 0) {
    Write-Output ("[WARN] Still warming up: " + (($pending | Sort-Object) -join ', ') + '. Check backend\deploy\rehealth\.local-runtime\*.log')
}

if (-not [string]::IsNullOrWhiteSpace($TunnelKeyPath)) {
    Write-Output ''
    Write-Output "Starting SSH reverse tunnel to $TunnelDest (remote 18080 -> local 8080)..."
    & (Join-Path $repoRoot 'tools\dev-tunnel\start_tunnel.ps1') -KeyPath $TunnelKeyPath -Dest $TunnelDest
}

Write-Output ''
Write-Output '=== Deployment Complete ==='
Write-Output 'Dev SMS mode (JEECG_SMS_DEV_MODE=true) is enabled by default -> registration verification code is 123456.'
Write-Output 'Built-in QA accounts (password: 123456): local_app_9101_02 (App), local_insurance_manager_01 (Insurer).'
