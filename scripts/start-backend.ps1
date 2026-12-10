[CmdletBinding()]
param(
    [string]$ConfigFile,
    [switch]$UseJar
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not $ConfigFile) {
    $ConfigFile = Join-Path $projectRoot 'config\application-windows-local.properties'
}
if (-not (Test-Path -LiteralPath $ConfigFile -PathType Leaf)) {
    throw "Local configuration missing: $ConfigFile. Copy the .example file and configure the project account."
}
$configPath = (Resolve-Path -LiteralPath $ConfigFile).Path
$previousConfig = $env:SPRING_CONFIG_ADDITIONAL_LOCATION
$exitCode = 1
Push-Location -LiteralPath $projectRoot
try {
    $env:SPRING_CONFIG_ADDITIONAL_LOCATION = ([Uri]$configPath).AbsoluteUri
    if ($UseJar) {
        $jarPath = Join-Path $projectRoot 'backend\target\mind-canvas-backend-0.1.0.jar'
        if (-not (Test-Path -LiteralPath $jarPath -PathType Leaf)) {
            throw 'Backend JAR missing. Run mvn -f backend/pom.xml package first.'
        }
        & java -jar $jarPath
    } else {
        & mvn -f (Join-Path $projectRoot 'backend\pom.xml') spring-boot:run
    }
    $exitCode = $LASTEXITCODE
} finally {
    $env:SPRING_CONFIG_ADDITIONAL_LOCATION = $previousConfig
    Pop-Location
}
exit $exitCode
