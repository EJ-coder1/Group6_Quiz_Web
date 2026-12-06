$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    New-Item -ItemType Directory -Force target\verification | Out-Null
    $sources = Get-ChildItem src\main\java,src\test\java -Recurse -Filter *.java
    & javac --release 17 -encoding UTF-8 -d target\verification $sources.FullName
    if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed.' }
    Copy-Item src\main\resources\* target\verification -Force
    & java -cp target\verification app.IntegrationTest
    if ($LASTEXITCODE -ne 0) { throw 'Integration tests failed.' }
} finally { Pop-Location }
