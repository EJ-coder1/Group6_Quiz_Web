$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    New-Item -ItemType Directory -Force target\classes | Out-Null
    $sources = Get-ChildItem src\main\java -Recurse -Filter *.java
    & javac --release 17 -encoding UTF-8 -d target\classes $sources.FullName
    if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed.' }
    Copy-Item src\main\resources\* target\classes -Force
    & jar --create --file Group6_Quiz_Web.jar --main-class app.Server -C target\classes .
    if ($LASTEXITCODE -ne 0) { throw 'JAR packaging failed.' }
    Write-Output 'Built Group6_Quiz_Web.jar'
} finally { Pop-Location }
