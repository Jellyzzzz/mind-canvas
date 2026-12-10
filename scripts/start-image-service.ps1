[CmdletBinding()]
param(
    [ValidateRange(1, 65535)]
    [int]$Port = 8000
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$serviceRoot = Join-Path $projectRoot 'image-service'
$pythonPath = Join-Path $serviceRoot '.venv-win\Scripts\python.exe'
if (-not (Test-Path -LiteralPath $pythonPath -PathType Leaf)) {
    throw 'Windows virtual environment missing. Follow the Python setup in README.md to create image-service/.venv-win.'
}

$exitCode = 1
Push-Location -LiteralPath $serviceRoot
try {
    & $pythonPath -m uvicorn app.main:app --host 127.0.0.1 --port $Port
    $exitCode = $LASTEXITCODE
} finally {
    Pop-Location
}
exit $exitCode
