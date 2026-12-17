[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$scriptDir = $PSScriptRoot
$repoRoot = (Resolve-Path (Join-Path $scriptDir '..\..\..')).Path
$workspaceParent = Split-Path -Parent $repoRoot
$envExample = Join-Path $scriptDir '.env.example'
$envFile = Join-Path $scriptDir '.env'
$secretsDir = Join-Path $scriptDir 'secrets'

if (-not (Test-Path -LiteralPath $envExample -PathType Leaf)) {
    throw "[ERROR] Missing $envExample"
}

if (-not (Test-Path -LiteralPath $envFile -PathType Leaf)) {
    Copy-Item -LiteralPath $envExample -Destination $envFile
    Write-Output "[CREATED] $envFile (copied from .env.example)"
} else {
    Write-Output "[EXISTS]  $envFile (preserved)"
}

New-Item -ItemType Directory -Force -Path $secretsDir | Out-Null

function New-RandomHexSecret {
    param([int]$ByteCount = 24)
    $bytes = New-Object byte[] $ByteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    return ([System.BitConverter]::ToString($bytes).Replace('-', '').ToLowerInvariant())
}

function Write-Utf8NoBom {
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][AllowEmptyString()][string]$Value
    )
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($Path, $Value, $utf8NoBom)
}

$localSecrets = @(
    'software_db_password',
    'software_db_root_password',
    'hardware_db_password',
    'redis_password',
    'internal_service_credential',
    'grafana_admin_password',
    'nacos_auth_token',
    'nacos_identity_key',
    'nacos_identity_value'
)

$externalSecrets = @(
    'provider_credential',
    'vision_provider_credential',
    'aliyun_sms_access_key_id',
    'aliyun_sms_access_key_secret',
    'kafka_sasl_jaas_config',
    'kafka_truststore.p12',
    'kafka_truststore_password',
    'model_artifact_public_key.pem'
)

$generatedCount = 0
$preservedCount = 0

foreach ($name in $localSecrets) {
    $target = Join-Path $secretsDir $name
    $hasContent = (Test-Path -LiteralPath $target -PathType Leaf) -and ((Get-Item -LiteralPath $target).Length -gt 0)
    if (-not $hasContent) {
        Write-Utf8NoBom -Path $target -Value (New-RandomHexSecret 24)
        Write-Output "[GENERATED] secrets/$name"
        $generatedCount++
    } else {
        Write-Output "[EXISTS]    secrets/$name (non-empty, preserved)"
        $preservedCount++
    }
}

$configuredExternal = @()
$emptyPlaceholders = @()

foreach ($name in $externalSecrets) {
    $target = Join-Path $secretsDir $name
    if (-not (Test-Path -LiteralPath $target -PathType Leaf)) {
        Write-Utf8NoBom -Path $target -Value ''
        Write-Output "[CREATED]   secrets/$name (empty placeholder)"
    }
    if ((Get-Item -LiteralPath $target).Length -gt 0) {
        $configuredExternal += $name
    } else {
        $emptyPlaceholders += $name
    }
}

Write-Output ''
Write-Output '=== Secrets Summary ==='
Write-Output "Local generated: $generatedCount, local preserved: $preservedCount"
if ($configuredExternal.Count -gt 0) {
    Write-Output ("Configured external/TLS secrets: " + ($configuredExternal -join ', '))
} else {
    Write-Output 'Configured external/TLS secrets: (none)'
}
if ($emptyPlaceholders.Count -gt 0) {
    Write-Output 'Empty optional/external placeholders (fill as needed, e.g. DeepSeek key in secrets/provider_credential):'
    foreach ($name in $emptyPlaceholders) {
        Write-Output "  - secrets/$name"
    }
}

Write-Output ''
Write-Output '=== Toolchain Check ==='
$missingTools = 0

$dockerCmd = Get-Command docker -ErrorAction SilentlyContinue
if ($null -ne $dockerCmd) {
    $composeOut = & docker compose version 2>&1
    if ($LASTEXITCODE -eq 0) {
        Write-Output "[OK] docker & docker compose: $($composeOut | Select-Object -First 1)"
    } else {
        Write-Output "[WARN] docker found ($($dockerCmd.Source)), but 'docker compose' failed. Ensure Docker Desktop is running."
        $missingTools++
    }
} else {
    Write-Output '[MISSING] docker (install Docker Desktop for Windows with WSL2 enabled)'
    $missingTools++
}

function Resolve-JavaBin {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME 'bin\java.exe') }
    $localJdks = Get-ChildItem -Path (Join-Path $workspaceParent '.local') -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue
    foreach ($jdk in $localJdks) { $candidates += (Join-Path $jdk.FullName 'bin\java.exe') }
    $pathJava = Get-Command java -ErrorAction SilentlyContinue
    if ($null -ne $pathJava) { $candidates += $pathJava.Source }
    foreach ($c in $candidates) {
        if ($c -and (Test-Path -LiteralPath $c -PathType Leaf)) { return $c }
    }
    return $null
}

$javaBin = Resolve-JavaBin
if ($null -ne $javaBin) {
    $verLine = (& $javaBin -version 2>&1 | Select-Object -First 1) -as [string]
    Write-Output "[OK] java: $javaBin ($verLine)"
} else {
    Write-Output '[MISSING] java >= 17 (install Temurin JDK 17 or set JAVA_HOME)'
    $missingTools++
}

$mvnCmd = Get-Command mvn -ErrorAction SilentlyContinue
$localMvn = Get-ChildItem -Path (Join-Path $workspaceParent '.local') -Directory -Filter 'apache-maven-*' -ErrorAction SilentlyContinue |
    ForEach-Object { Join-Path $_.FullName 'bin\mvn.cmd' } |
    Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } |
    Select-Object -First 1
if ($null -ne $localMvn) {
    Write-Output "[OK] mvn (portable): $localMvn"
} elseif ($null -ne $mvnCmd) {
    Write-Output "[OK] mvn: $($mvnCmd.Source)"
} else {
    Write-Output '[MISSING] mvn (install Apache Maven 3.9+)'
    $missingTools++
}

$pyCandidates = @(
    (Join-Path $repoRoot 'model-service\.venv\Scripts\python.exe'),
    (Join-Path $workspaceParent '.local\model\Scripts\python.exe')
)
$pyCmd = Get-Command python -ErrorAction SilentlyContinue
if ($null -ne $pyCmd) { $pyCandidates += $pyCmd.Source }
$resolvedPy = $pyCandidates | Where-Object { $_ -and (Test-Path -LiteralPath $_ -PathType Leaf) } | Select-Object -First 1
if ($null -ne $resolvedPy) {
    $pyVer = (& $resolvedPy --version 2>&1 | Select-Object -First 1) -as [string]
    Write-Output "[OK] python: $resolvedPy ($pyVer)"
} else {
    Write-Output '[MISSING] python 3.11+ (install Python 3.11 and create model-service\.venv)'
    $missingTools++
}

if ($missingTools -gt 0) {
    Write-Output ''
    Write-Output "[WARN] $missingTools prerequisite tool check(s) need attention before full build/launch."
}
