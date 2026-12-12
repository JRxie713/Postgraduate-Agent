param([switch]$Offline)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
Push-Location (Join-Path $repo 'backend')
try {
    $selection = 'LearningCenterTest,LearningApiTest,JwtSessionTest,SecurityChainTest,AuthServiceTest,PracticeQuestionSupportTest,PracticeServiceTest,MockExamServiceTest'
    $arguments = @("-Dtest=$selection", 'test')
    if ($Offline) { $arguments = @('-o') + $arguments }
    $started = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    # Prefer installed Maven; wrapper is available on machines without Maven.
    if (Get-Command mvn -ErrorAction SilentlyContinue) { & mvn @arguments }
    else { & .\mvnw.cmd @arguments }
    $testExit = $LASTEXITCODE
    & python (Join-Path $PSScriptRoot 'export_results.py') --since $started
    if ($LASTEXITCODE -ne 0) { throw 'Report export failed; inspect compilation/test output.' }
    if ($testExit -ne 0) { throw 'Tests failed. Results were exported; inspect failure cases.' }
} finally { Pop-Location }
