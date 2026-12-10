[CmdletBinding()]
param(
    [ValidateSet('happy', 'breach', 'both', 'deploy', 'workers')]
    [string]$Scenario = 'both',
    [switch]$Build
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $projectRoot
try {
    # Read data only: never dot-source or execute a downloaded Console credential file.
    if (Test-Path -LiteralPath '.env') {
        foreach ($line in Get-Content -LiteralPath '.env') {
            $trimmed = $line.Trim()
            if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
            if ($trimmed -notmatch '^(CAMUNDA_CLUSTER_ID|CAMUNDA_CLUSTER_REGION|CAMUNDA_CLIENT_ID|CAMUNDA_CLIENT_SECRET|INCIDENT_CONFIG_DIR|INCIDENT_REPORT_DIR)=(.*)$') {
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
    foreach ($key in @('CAMUNDA_CLUSTER_ID', 'CAMUNDA_CLUSTER_REGION', 'CAMUNDA_CLIENT_ID', 'CAMUNDA_CLIENT_SECRET')) {
        if (-not [Environment]::GetEnvironmentVariable($key, 'Process')) { throw "Set $key in your local .env file." }
    }
    $javaArguments = @('-jar', $jar)
    if ($Scenario -in @('deploy', 'workers')) { $javaArguments += $Scenario }
    else { $javaArguments += @('scenario', $Scenario) }
    & java @javaArguments
    if ($LASTEXITCODE -ne 0) { throw "Camunda command failed: $Scenario. Check the worker log and Operate." }
}
finally { Pop-Location }
