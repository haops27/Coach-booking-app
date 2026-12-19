param(
    [string]$Psql = 'psql',
    [string]$DbHost = '127.0.0.1',
    [int]$Port = 5432,
    [Parameter(Mandatory=$true)][string]$Database,
    [Parameter(Mandatory=$true)][string]$UserName
)
$ErrorActionPreference = 'Stop'
# PGPASSWORD/pgpass may be supplied by the operator; do not put secrets in arguments.
# Reference fixture wraps its synthetic changes in BEGIN/ROLLBACK.
$fixture = Join-Path $PSScriptRoot '../docs/database/validate_schema.sql'
& $Psql -X -h $DbHost -p $Port -U $UserName -d $Database -v ON_ERROR_STOP=1 -f $fixture
if ($LASTEXITCODE -ne 0) { throw 'Schema validation failed. See psql output.' }
& $Psql -X -h $DbHost -p $Port -U $UserName -d $Database -v ON_ERROR_STOP=1 -c "SELECT count(*) AS business_tables FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' AND table_name NOT IN ('auth_credentials','flyway_schema_history'); SELECT count(*) AS capacity_triggers FROM pg_trigger WHERE NOT tgisinternal; SELECT to_regclass('public.v_booking_money') AS money_view;"
if ($LASTEXITCODE -ne 0) { throw 'Schema inventory failed.' }
