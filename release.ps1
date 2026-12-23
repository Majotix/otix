$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

function Invoke-Git {
    & git @args
    if ($LASTEXITCODE -ne 0) { throw "Git command failed: git $args" }
}

$repo = 'Majotix/otix'
$temp = $null
try {
    if (Test-Path -LiteralPath 'loader') { throw 'This script only supports the standard mod without a loader directory.' }
    if (-not (Test-Path -LiteralPath '.git')) { throw 'Run this script from the repository root.' }
    $branch = (& git branch --show-current).Trim()
    if ($LASTEXITCODE -ne 0 -or $branch -ne 'main') { throw 'The current branch must be main.' }
    $origin = (& git remote get-url origin).Trim()
    if ($LASTEXITCODE -ne 0 -or $origin -notmatch '^(git@github\.com:|https://github\.com/)Majotix/otix(\.git)?$') {
        throw 'Origin must point to Majotix/otix.'
    }
    & git diff --cached --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Commit or unstage existing staged changes first.' }
    Invoke-Git fetch origin
    & git merge-base --is-ancestor origin/main HEAD
    if ($LASTEXITCODE -ne 0) { throw 'Local main is behind or diverged. Update it first.' }
    $properties = Get-Content -LiteralPath 'gradle.properties' -Raw
    $match = [regex]::Match($properties, '(?m)^version=(\d+\.\d+\.\d+)\s*$')
    if (-not $match.Success) { throw 'Expected version=MAJOR.MINOR.PATCH.' }
    $version = $match.Groups[1].Value
    $tag = "v$version"
    & gh repo view $repo --json nameWithOwner --jq '.nameWithOwner' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Cannot access the GitHub repository.' }
    & gh release view $tag --repo $repo --json tagName 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) { throw "Release $tag already exists. Increase the version first." }

    $temp = Join-Path ([IO.Path]::GetTempPath()) ('otix-release-' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $temp | Out-Null
    foreach ($path in @('src','gradle','gradlew','gradlew.bat','build.gradle','settings.gradle','gradle.properties')) {
        Copy-Item -LiteralPath $path -Destination $temp -Recurse
    }
    if (-not $env:JAVA_HOME -and (Test-Path -LiteralPath "$HOME\.jdks\openjdk-26.0.1")) {
        $env:JAVA_HOME = "$HOME\.jdks\openjdk-26.0.1"
    }
    if ($env:JAVA_HOME) { $env:Path = "$env:JAVA_HOME\bin;$env:Path" }
    Push-Location -LiteralPath $temp
    try {
        & .\gradlew.bat build --no-daemon
        if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed.' }
    } finally { Pop-Location }
    $jar = Join-Path $temp "build\libs\otix-$version.jar"
    if (-not (Test-Path -LiteralPath $jar)) { throw "JAR not found: $jar" }
    Invoke-Git add -A -- src gradle gradlew gradlew.bat build.gradle settings.gradle gradle.properties .gitignore release.bat release.ps1
    & git diff --cached --quiet
    if ($LASTEXITCODE -eq 1) { Invoke-Git commit -m "release: Otix $tag" }
    elseif ($LASTEXITCODE -ne 0) { throw 'Could not inspect staged changes.' }
    Invoke-Git push origin main
    & gh release create $tag $jar --repo $repo --target main --title "Otix $version" --notes "Otix $version for Minecraft 26.3 (Fabric)." --latest
    if ($LASTEXITCODE -ne 0) { throw 'Release creation failed. The commit may already be pushed.' }
} catch {
    Write-Error $_
    exit 1
} finally {
    if ($temp -and (Test-Path -LiteralPath $temp)) { Remove-Item -LiteralPath $temp -Recurse -Force }
}
