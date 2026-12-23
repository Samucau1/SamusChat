<#
Verify an existing DPAPI backup in a disposable, network-isolated PostgreSQL.
No credentials, production connections, or plaintext host files are used.
SQL upgrades are rehearsed; this is not a deployable migrated database.
#>
[CmdletBinding()]
param([Parameter(Mandatory=$true)][string]$BackupDirectory)
$ErrorActionPreference = 'Stop'
$taskWorkspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskPrivateRoot = Join-Path $taskWorkspace 'logs/private-backups'
$taskBackup = (Resolve-Path -LiteralPath $BackupDirectory).Path
if (-not $taskBackup.StartsWith($taskPrivateRoot + [IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { throw 'Backup must be under logs/private-backups.' }
$taskManifest = Get-Content -LiteralPath (Join-Path $taskBackup 'manifest.json') -Raw | ConvertFrom-Json
$taskArchive = Join-Path $taskBackup 'database.dump.dpapi'
if ((Get-FileHash -LiteralPath $taskArchive -Algorithm SHA256).Hash -ne $taskManifest.encryptedSha256) { throw 'Encrypted archive checksum mismatch.' }
Add-Type -AssemblyName System.Security
$taskBytes = [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($taskArchive),$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)
$taskHash = [Security.Cryptography.SHA256]::Create()
try { $taskPlainHash = [BitConverter]::ToString($taskHash.ComputeHash($taskBytes)).Replace('-','') } finally { $taskHash.Dispose() }
if ($taskPlainHash -ne $taskManifest.plaintextSha256) { [Array]::Clear($taskBytes,0,$taskBytes.Length); throw 'Decrypted archive checksum mismatch.' }
$taskContainer = $null
function Invoke-BackupQuery([string]$Sql) {
    $taskResult = & docker exec $taskContainer psql -XAt -U postgres -d samuschat -v ON_ERROR_STOP=1 -c $Sql
    if ($LASTEXITCODE) { throw 'Isolated verification query failed.' }
    return $taskResult
}
function Get-BackupFingerprints {
    foreach ($taskTable in $taskTables) {
        if ($taskTable -cnotmatch '^[a-z_]+$') { throw 'Unexpected table name.' }
        # These columns are additive migrations after the original deployment.
        Invoke-BackupQuery "select md5(coalesce(string_agg(h,'' order by h),'')) from (select md5((to_jsonb(r)-'invite_code'-'edited_at'-'muted'-'camera_enabled'-'sharing')::text) h from public.$taskTable r) s"
    }
}
try {
    $taskContainer = (& docker run -d --rm --network none --label samuschat.validation=backup-restore --tmpfs /var/lib/postgresql/data --tmpfs /verify -e POSTGRES_HOST_AUTH_METHOD=trust -e POSTGRES_DB=samuschat postgres:16-alpine).Trim()
    if ($LASTEXITCODE -or $taskContainer -cnotmatch '^[a-f0-9]{64}$') { throw 'Could not create the isolated PostgreSQL container.' }
    $taskReady = $false
    foreach ($taskAttempt in 1..45) {
        & docker exec $taskContainer pg_isready -U postgres -d samuschat *> $null
        if (!$LASTEXITCODE) { $taskReady = $true; break }
        Start-Sleep -Seconds 1
    }
    if (!$taskReady) { throw 'Isolated PostgreSQL did not become ready.' }
    $taskProcessInfo = New-Object Diagnostics.ProcessStartInfo
    $taskProcessInfo.FileName = 'docker'
    $taskProcessInfo.Arguments = "exec -i $taskContainer sh -c `"cat > /verify/backup`""
    $taskProcessInfo.RedirectStandardInput = $true
    $taskProcessInfo.UseShellExecute = $false
    $taskProcess = [Diagnostics.Process]::Start($taskProcessInfo)
    try {
        $taskProcess.StandardInput.BaseStream.Write($taskBytes,0,$taskBytes.Length)
        $taskProcess.StandardInput.BaseStream.Close();$taskProcess.WaitForExit()
        if ($taskProcess.ExitCode) { throw 'Archive transfer failed.' }
    } finally { [Array]::Clear($taskBytes,0,$taskBytes.Length);$taskProcess.Dispose() }
    foreach ($taskSection in 'pre-data','data','post-data') {
        if ($taskSection -eq 'pre-data') {
            $taskDdl = & docker exec $taskContainer pg_restore --section=pre-data --no-owner --no-privileges -f - /verify/backup
            if ($LASTEXITCODE) { throw 'Schema extraction failed.' }
            # Render metadata has no vanilla PostgreSQL equivalent; preserve all other DDL.
            $taskDdl | Where-Object { $_ -cnotmatch '^ALTER TABLE ONLY public\.\w+ ALTER COLUMN \w+ SET \(pg_attver=[0-9]+\);$' } | & docker exec -i $taskContainer psql -Xq -U postgres -d samuschat -v ON_ERROR_STOP=1 --single-transaction | Out-Null
        } else {
            & docker exec $taskContainer pg_restore --section=$taskSection --no-owner --no-privileges --exit-on-error --single-transaction -U postgres -d samuschat /verify/backup
        }
        if ($LASTEXITCODE) { throw "Restore failed for $taskSection." }
    }
    $taskTables = @(Invoke-BackupQuery "select tablename from pg_tables where schemaname='public' order by 1")
    $taskBefore = @(Get-BackupFingerprints)
    $taskVersion = [int](Invoke-BackupQuery "select max(version::integer) from flyway_schema_history where success")
    $taskApplied = @()
    $taskMigrations = Get-ChildItem -LiteralPath (Join-Path $taskWorkspace 'chatapp-backend/src/main/resources/db/migration') -Filter 'V*__*.sql' | Sort-Object { [int]($_.Name.Split('_')[0].Substring(1)) }
    foreach ($taskMigration in $taskMigrations) {
        $taskNumber = [int]($taskMigration.Name.Split('_')[0].Substring(1))
        if ($taskNumber -le $taskVersion) { continue }
        Get-Content -LiteralPath $taskMigration.FullName -Raw | & docker exec -i $taskContainer psql -Xq -U postgres -d samuschat -v ON_ERROR_STOP=1 --single-transaction | Out-Null
        if ($LASTEXITCODE) { throw "SQL rehearsal failed: $($taskMigration.Name)" }
        $taskApplied += $taskMigration.Name
    }
    $taskAfter = @(Get-BackupFingerprints)
    if (($taskBefore -join ',') -ne ($taskAfter -join ',')) { throw 'Existing row fingerprints changed during the SQL upgrade.' }
    $taskMediaColumns = [int](Invoke-BackupQuery "select count(*) from information_schema.columns where table_schema='public' and table_name='voice_presences' and column_name in ('muted','camera_enabled','sharing')")
    if ($taskMediaColumns -ne 3) { throw 'Voice presence schema is incomplete.' }
    $taskReport = [ordered]@{ verifiedUtc=(Get-Date).ToUniversalTime().ToString('o'); encryptedHashVerified=$true; plaintextHashVerified=$true; restoreTested=$true; network='none'; originalTables=$taskTables.Count; existingRowsPreserved=$true; rehearsedMigrations=$taskApplied; mediaColumnsVerified=$true; productionChanged=$false; readyToDeploy=$false }
    $taskReport | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $taskBackup 'verification-web-20261201.json') -Encoding UTF8
    Write-Output "Backup restored in isolation; $($taskTables.Count) original tables preserved; $($taskApplied.Count) SQL migrations rehearsed. Production unchanged."
} finally {
    if ($null -ne $taskBytes) { [Array]::Clear($taskBytes,0,$taskBytes.Length) }
    if ($taskContainer -cmatch '^[a-f0-9]{64}$') {
        $taskInspection = (& docker inspect $taskContainer | ConvertFrom-Json)[0]
        if ($LASTEXITCODE -eq 0 -and $taskInspection.Config.Labels.'samuschat.validation' -eq 'backup-restore' -and $taskInspection.HostConfig.NetworkMode -eq 'none') { & docker stop $taskContainer | Out-Null }
    }
}
