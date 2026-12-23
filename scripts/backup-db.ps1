# Saves the whole database to a dated file. Only reads the database and never deletes old backups.
# The app may keep running. How to run it and how to restore: see "Database backup" in PROJECT_OVERVIEW.md.
param([string]$Folder = (Join-Path $PSScriptRoot '..\backups'))

$ErrorActionPreference = 'Stop'
$compose = Join-Path $PSScriptRoot '..\docker-compose.yml'

function Assert-Ok([string]$step) {
    if ($LASTEXITCODE -ne 0) { throw "Backup FAILED: $step (exit code $LASTEXITCODE)" }
}

$container = docker compose -f $compose ps -q db
Assert-Ok 'cannot reach Docker, is it running?'
if (-not $container) { throw 'Backup FAILED: the database is not running, start it with: docker compose up -d' }

New-Item -ItemType Directory -Force $Folder | Out-Null
$name = 'bikes-{0}.dump' -f (Get-Date -Format 'yyyy-MM-dd-HHmmss')
$target = Join-Path (Resolve-Path $Folder).ProviderPath $name
$inside = "/tmp/$name"

# written inside the container and copied out, because PowerShell pipes corrupt binary data
try {
    docker exec $container pg_dump -U bikes -d bikes -Fc -f $inside
    Assert-Ok 'pg_dump'
    docker exec $container pg_restore -f /dev/null $inside
    Assert-Ok 'the dump cannot be read back'
    docker cp -q "${container}:$inside" $target
    Assert-Ok 'copying the file'
    $size = [long](docker exec $container stat -c %s $inside)
    Assert-Ok 'reading the file size'
    if ((Get-Item $target).Length -ne $size) { throw "Backup FAILED: $target is incomplete" }
} finally {
    docker exec $container rm -f $inside
}

'Backup saved: {0} ({1:N1} MB)' -f $target, ((Get-Item $target).Length / 1MB)
