[CmdletBinding()]
param(
    [switch]$SkipQaSeed
)

$ErrorActionPreference = 'Stop'

$scriptDir = $PSScriptRoot
$repoRoot = (Resolve-Path (Join-Path $scriptDir '..\..\..')).Path
$secretsDir = Join-Path $scriptDir 'secrets'
$envFile = Join-Path $scriptDir '.env'
$sqlMysqlDir = Join-Path $repoRoot 'sql\mysql'
$swMigrationDir = Join-Path $repoRoot 'backend\jeecg-boot\jeecg-boot-module\jeecg-module-rehealth\src\main\resources\db\software\mysql'
$hwMigrationFile = Join-Path $repoRoot 'backend\jeecg-boot\jeecg-boot-module\jeecg-module-rehealth\src\main\resources\db\hardware\mysql\V2__add_sleep_total_minutes.sql'

if (-not (Test-Path -LiteralPath $envFile -PathType Leaf)) {
    throw "[ERROR] Missing $envFile. Run backend\deploy\rehealth\bootstrap-win-env.ps1 first."
}

function Read-SecretFile {
    param([Parameter(Mandatory)][string]$Name)
    $file = Join-Path $secretsDir $Name
    if (-not (Test-Path -LiteralPath $file -PathType Leaf) -or (Get-Item -LiteralPath $file).Length -eq 0) {
        throw "[ERROR] Missing or empty secret file: $file"
    }
    return (Get-Content -LiteralPath $file -Raw).Trim()
}

$softwareDbPassword = Read-SecretFile 'software_db_password'
$hardwareDbPassword = Read-SecretFile 'hardware_db_password'

function Invoke-Compose {
    param([Parameter(Mandatory)][string[]]$ArgsList)
    & docker compose `
        --env-file $envFile `
        -f (Join-Path $scriptDir 'docker-compose.yml') `
        -f (Join-Path $scriptDir 'docker-compose.local-infra.yml') `
        --profile development `
        @ArgsList
}

$softwareContainer = (Invoke-Compose @('ps', '-q', 'software-db') | Select-Object -First 1)
$hardwareContainer = (Invoke-Compose @('ps', '-q', 'hardware-db') | Select-Object -First 1)

if ([string]::IsNullOrWhiteSpace($softwareContainer)) {
    throw '[ERROR] software-db container is not running. Start local infra containers first.'
}
if ([string]::IsNullOrWhiteSpace($hardwareContainer)) {
    throw '[ERROR] hardware-db container is not running. Start local infra containers first.'
}

$softwareContainer = $softwareContainer.Trim()
$hardwareContainer = $hardwareContainer.Trim()

Write-Output "Waiting for software-db ($softwareContainer)..."
$swReady = $false
for ($attempt = 1; $attempt -le 60; $attempt++) {
    & docker exec -e "MYSQL_PWD=$softwareDbPassword" $softwareContainer `
        mysqladmin ping -h 127.0.0.1 -u rehealth_software --silent 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) {
        $swReady = $true
        break
    }
    Start-Sleep -Seconds 2
}
if (-not $swReady) { throw '[ERROR] Timed out waiting for software-db health.' }
Write-Output '[OK] software-db is ready.'

Write-Output "Waiting for hardware-db ($hardwareContainer)..."
$hwReady = $false
for ($attempt = 1; $attempt -le 60; $attempt++) {
    & docker exec -e "PGPASSWORD=$hardwareDbPassword" $hardwareContainer `
        pg_isready -U rehealth_hardware -d rehealth_hardware 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) {
        $hwReady = $true
        break
    }
    Start-Sleep -Seconds 2
}
if (-not $hwReady) { throw '[ERROR] Timed out waiting for hardware-db health.' }
Write-Output '[OK] hardware-db is ready.'

function Invoke-MySqlScalar {
    param([Parameter(Mandatory)][string]$Query)
    $out = & docker exec -i -e "MYSQL_PWD=$softwareDbPassword" $softwareContainer `
        mysql --default-character-set=utf8mb4 -N -B -u rehealth_software rehealth_software -e $Query
    if ($LASTEXITCODE -ne 0) {
        throw "[ERROR] MySQL scalar query failed: $Query"
    }
    return (($out | Select-Object -First 1) -as [string]).Trim()
}

function Invoke-MySqlFile {
    param([Parameter(Mandatory)][string]$FilePath)
    if (-not (Test-Path -LiteralPath $FilePath -PathType Leaf)) {
        throw "[ERROR] SQL file not found: $FilePath"
    }
    # Use cmd /c binary redirection so UTF-8 SQL bytes stream cleanly into docker exec stdin on PowerShell 5.1.
    $escapedFile = $FilePath.Replace('"', '""')
    $prevPwd = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $softwareDbPassword
        & cmd.exe /c "docker exec -i -e MYSQL_PWD $softwareContainer mysql --default-character-set=utf8mb4 -u rehealth_software rehealth_software < `"$escapedFile`""
        if ($LASTEXITCODE -ne 0) {
            throw "[ERROR] MySQL import failed for: $FilePath"
        }
    } finally {
        if ($null -eq $prevPwd) {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_PWD = $prevPwd
        }
    }
}

$baseTableCount = [int](Invoke-MySqlScalar "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('sys_user', 'rehealth_patient_profile');")
if ($baseTableCount -lt 2) {
    Write-Output 'Base tables missing in rehealth_software; importing 01_schema.sql and 03_init_data.sql...'
    Invoke-MySqlFile (Join-Path $sqlMysqlDir '01_schema.sql')
    Invoke-MySqlFile (Join-Path $sqlMysqlDir '03_init_data.sql')
    Write-Output '[OK] Imported 01_schema.sql and 03_init_data.sql.'
} else {
    Write-Output '[SKIP] Base tables sys_user and rehealth_patient_profile already exist.'
}

if (-not $SkipQaSeed) {
    $qaSeedCount = [int](Invoke-MySqlScalar "SELECT COUNT(*) FROM sys_user WHERE username = 'local_insurance_manager_01';")
    if ($qaSeedCount -eq 0) {
        Write-Output 'Importing QA seeds (04_test_data.sql and 05_testdata_qa.sql)...'
        Invoke-MySqlFile (Join-Path $sqlMysqlDir '04_test_data.sql')
        Invoke-MySqlFile (Join-Path $sqlMysqlDir '05_testdata_qa.sql')
        Write-Output '[OK] Imported 04_test_data.sql and 05_testdata_qa.sql (QA accounts password: 123456).'
    } else {
        Write-Output '[SKIP] QA seed user local_insurance_manager_01 already present.'
    }
} else {
    Write-Output '[SKIP] -SkipQaSeed enabled; skipping 04_test_data.sql and 05_testdata_qa.sql.'
}

function Test-MigrationRecorded {
    param([Parameter(Mandatory)][string]$Version)
    $cnt = [int](Invoke-MySqlScalar "SELECT COUNT(*) FROM rehealth_schema_migration WHERE version = '$Version';")
    return $cnt -gt 0
}

function Apply-SoftwareMigration {
    param(
        [Parameter(Mandatory)][string]$Version,
        [Parameter(Mandatory)][string]$FileName
    )
    $filePath = Join-Path $swMigrationDir $FileName
    if (Test-MigrationRecorded $Version) {
        Write-Output "[SKIP] $Version ($FileName) already recorded."
        return
    }
    switch ($Version) {
        'software-V20260822.1' {
            $tblExists = [int](Invoke-MySqlScalar "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_viomi_measurement_plan';")
            if ($tblExists -eq 0) {
                Write-Output "Applying $FileName..."
                Invoke-MySqlFile $filePath
            } else {
                Write-Output "[SKIP] Table rehealth_viomi_measurement_plan already exists; recording $Version."
            }
            Invoke-MySqlScalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('$Version');" | Out-Null
            Write-Output "[OK] $Version"
            return
        }
        'software-V20260825.3' {
            $colExists = [int](Invoke-MySqlScalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_insurance_policy' AND COLUMN_NAME = 'default_plan_id';")
            if ($colExists -gt 0) {
                Write-Output "[SKIP] Column default_plan_id already exists; recording $Version."
                Invoke-MySqlScalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('$Version');" | Out-Null
                return
            }
        }
        'software-V20260826.3' {
            $colExists = [int](Invoke-MySqlScalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehealth_insurance_policy' AND COLUMN_NAME = 'assigned_at';")
            if ($colExists -gt 0) {
                Write-Output "[SKIP] Column assigned_at already exists; recording $Version."
                Invoke-MySqlScalar "INSERT IGNORE INTO rehealth_schema_migration(version) VALUES ('$Version');" | Out-Null
                return
            }
        }
    }
    Write-Output "Applying $FileName..."
    Invoke-MySqlFile $filePath
    Write-Output "[OK] $Version"
}

$softwareMigrations = @(
    @('software-V20260821.1', 'V20260821_1__add_password_management.sql'),
    @('software-V20260822.1', 'V20260822_1__create_viomi_measurement_plan.sql'),
    @('software-V20260825.1', 'V20260825_1__create_insurance_assignment_relations.sql'),
    @('software-V20260825.2', 'V20260825_2__migrate_legacy_assignment_relations.sql'),
    @('software-V20260825.3', 'V20260825_3__add_policy_default_plan.sql'),
    @('software-V20260825.4', 'V20260825_4__create_plan_catalog.sql'),
    @('software-V20260826.1', 'V20260826_1__grant_policy_import_to_manager.sql'),
    @('software-V20260826.2', 'V20260826_2__grant_policy_import_to_org_admin.sql'),
    @('software-V20260826.3', 'V20260826_3__make_policy_assignable.sql'),
    @('software-V20260826.4', 'V20260826_4__create_policy_user_links.sql'),
    @('software-V20260826.5', 'V20260826_5__create_employee_qr_and_scan_session.sql'),
    @('software-V20260827.1', 'V20260827_1__schema_hardening_collations_pks_and_third_role.sql'),
    @('software-V20260828.1', 'V20260828_1__insurance_assignment_invite_code.sql')
)

foreach ($entry in $softwareMigrations) {
    Apply-SoftwareMigration -Version $entry[0] -FileName $entry[1]
}

$sleepColCount = [int](Invoke-MySqlScalar "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'hardware_sleep_session' AND COLUMN_NAME = 'total_sleep_minutes';")
if ($sleepColCount -eq 0) {
    Write-Output 'Applying hardware/mysql/V2__add_sleep_total_minutes.sql to hardware_sleep_session...'
    Invoke-MySqlFile $hwMigrationFile
    Write-Output '[OK] Applied hardware/mysql/V2__add_sleep_total_minutes.sql.'
} else {
    Write-Output '[SKIP] hardware_sleep_session.total_sleep_minutes already exists.'
}

Write-Output ''
Write-Output '=== Windows Database Initialization Complete ==='
Write-Output 'MySQL (rehealth_software): schema, init data, QA seeds, migrations V20260821_1..V20260828_1, and hardware V2 are ready.'
Write-Output 'TimescaleDB (rehealth_hardware): device-service automatically runs Flyway V1..V5 on boot.'
