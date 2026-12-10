[CmdletBinding()]
param(
    [ValidateSet('happy', 'breach', 'both', 'deploy', 'workers')]
    [string]$Scenario = 'both',
    [switch]$Build,
    [ValidatePattern('^[A-Za-z0-9_.@-]+$')]
    [string]$VpsHost
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $projectRoot
try {
    if ($VpsHost) {
        if ($Build) { throw 'Build and upload the JAR before running the remote scenario.' }
        $command = if ($Scenario -eq 'workers') { 'up -d workers' }
                   elseif ($Scenario -eq 'deploy') { 'run --rm cli deploy' }
                   else { "run --rm cli scenario $Scenario" }
        & ssh -o BatchMode=yes $VpsHost "cd /srv/incident-escalation && docker compose -f deploy/compose.yaml $command"
        if ($LASTEXITCODE -ne 0) { throw "Remote Camunda command failed: $Scenario" }
        return
    }
    # Read data only: never dot-source or execute a downloaded Console credential file.
    if (Test-Path -LiteralPath '.env') {
        foreach ($line in Get-Content -LiteralPath '.env') {
            $trimmed = $line.Trim()
            if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
            if ($trimmed -notmatch '^(CAMUNDA_MODE|CAMUNDA_REST_ADDRESS|CAMUNDA_GRPC_ADDRESS|CAMUNDA_CLUSTER_ID|CAMUNDA_CLUSTER_REGION|CAMUNDA_CLIENT_ID|CAMUNDA_CLIENT_SECRET|INCIDENT_CONFIG_DIR|INCIDENT_REPORT_DIR)=(.*)$') {
                throw 'Invalid .env entry. Use the names and KEY=value format in .env.example.'
            }
            $key = $Matches[1]
            $value = $Matches[2].Trim()
            if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
                $value = $value.Substring(1, $value.Length - 2)
            }
            [Environment]::SetEnvironmentVariable($key, $value, 'Process')
        }
    }
    if ($Build) {
        & mvn -B verify
        if ($LASTEXITCODE -ne 0) { throw 'Maven verification failed.' }
    }
    $jar = Join-Path $projectRoot 'target/incident-escalation-0.1.0-SNAPSHOT.jar'
    if (-not (Test-Path -LiteralPath $jar)) { throw 'Build first with mvn -B verify (JDK 21+, Maven 3.9+).' }
    $requiredKeys = if ($env:CAMUNDA_MODE -eq 'self-managed') { @('CAMUNDA_REST_ADDRESS', 'CAMUNDA_GRPC_ADDRESS') }
                    else { @('CAMUNDA_CLUSTER_ID', 'CAMUNDA_CLUSTER_REGION', 'CAMUNDA_CLIENT_ID', 'CAMUNDA_CLIENT_SECRET') }
    foreach ($key in $requiredKeys) {
        if (-not [Environment]::GetEnvironmentVariable($key, 'Process')) { throw "Set $key in your local .env file." }
    }
    $javaArguments = @('-jar', $jar)
    if ($Scenario -in @('deploy', 'workers')) { $javaArguments += $Scenario }
    else { $javaArguments += @('scenario', $Scenario) }
    & java @javaArguments
    if ($LASTEXITCODE -ne 0) { throw "Camunda command failed: $Scenario. Check the worker log and Operate." }
}
finally { Pop-Location }
