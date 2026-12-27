#requires -Version 5.1
<#
.SYNOPSIS
    Prepare a checkout from the Game directory of the Realm 1.6.0 player ZIP.
.EXAMPLE
    .\tools\prepare-dev.ps1 -GameDir D:\Realm-1.6.0-Player\Game -CheckOnly
.EXAMPLE
    .\tools\prepare-dev.ps1 -GameDir D:\Realm-1.6.0-Player\Game -IncludeSmoke
.DESCRIPTION
    Use a freshly extracted copy. No downloads, build, or game launch.
    Only files in dev-files.sha256 can enter the checkout. Game saves, logs,
    account data and the packaged realmfrontier mod are intentionally excluded.
    Nothing is overwritten. A second run keeps local settings.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$GameDir,
    [switch]$IncludeSmoke,
    [switch]$CheckOnly
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$game = (Get-Item -LiteralPath $GameDir -Force).FullName
if (-not [IO.Directory]::Exists($game)) { throw 'GameDir must be a directory.' }
$runtime = @('game-lineage')
if ($IncludeSmoke) { $runtime += 'smoke-game-dev4' }
$plan = [Collections.Generic.List[object]]::new()
$known = @{}
$unchanged = 0
$preserved = 0

function Assert-PlainPath([string]$root, [string]$relative) {
    # Do not follow a junction or symbolic link in either tree.
    $cursor = $root
    foreach ($segment in @('') + ($relative -split '/')) {
        if ($segment) { $cursor = [IO.Path]::Combine($cursor, $segment) }
        if (-not (Test-Path -LiteralPath $cursor)) { break }
        if ((Get-Item -Force -LiteralPath $cursor).Attributes -band [IO.FileAttributes]::ReparsePoint) {
            throw "Refusing redirected path: $cursor"
        }
    }
}

# Finish validation before creating any directories or copying any files.
foreach ($line in Get-Content -LiteralPath (Join-Path $PSScriptRoot 'dev-files.sha256') -Encoding ASCII) {
    if ($line -match '^\s*(#|$)') { continue }
    if ($line -cnotmatch '^([a-f0-9]{64}) +(compile|fixture|runtime|default) +((?:mods|config|schematics|shaderpacks)/[a-zA-Z0-9_+./-]+|options\.txt)$') {
        throw "Invalid dependency lock row: $line"
    }
    $hash, $scope, $rel = $Matches[1], $Matches[2], $Matches[3]
    if ($known.ContainsKey($rel) -or $rel -match '(^|/)\.|//|\./|/$|^mods/realmfrontier|^config/(sodium-fingerprint.json|beyond_y-detected.txt)$') {
        throw "Unsafe or duplicate dependency: $rel"
    }
    $known[$rel] = $scope
    Assert-PlainPath $game $rel
    $source = Join-Path $game $rel
    if (-not [IO.File]::Exists($source) -or (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $hash) {
        throw "Missing or changed source: $rel. Use the Game folder from a fresh 1.6.0 player ZIP."
    }
    $roots = @($runtime)
    if ($scope -eq 'compile') { $roots += 'game' }
    if ($scope -eq 'fixture') { $roots += 'profiles/dev4' }
    foreach ($folder in $roots) {
        $target = "$folder/$rel"
        Assert-PlainPath $repo $target
        $dest = Join-Path $repo $target
        if ([IO.Directory]::Exists($dest)) { throw "Expected a file at $dest" }
        if ([IO.File]::Exists($dest)) {
            if ((Get-FileHash -LiteralPath $dest -Algorithm SHA256).Hash -eq $hash) { $unchanged++ }
            elseif ($scope -eq 'default') { $preserved++ }
            else { throw "Different file already exists at $dest. Resolve it manually or use a clean checkout." }
            continue
        }
        $plan.Add([pscustomobject]@{ Source=$source; Destination=$dest; Sha256=$hash })
    }
}
if ($known.Count -ne 123 -or @($known.Keys -like 'mods/*.jar').Count -ne 33 -or
    @($known.Values -eq 'compile').Count -ne 10 -or @($known.Values -eq 'fixture').Count -ne 5) {
    throw 'Unexpected or incomplete 1.6.0 dependency lock.'
}
foreach ($folder in $runtime + @('game')) {
    $dir = Join-Path $repo "$folder/mods"
    if (-not [IO.Directory]::Exists($dir)) { continue }
    foreach ($file in Get-ChildItem -LiteralPath $dir -Filter '*.jar' -File -Force) {
        $rel = "mods/$($file.Name)"
        if (-not $known.ContainsKey($rel) -or ($folder -eq 'game' -and $known[$rel] -ne 'compile')) {
            throw "Unexpected JAR at $($file.FullName). Resolve it manually or use a clean checkout."
        }
    }
}
Write-Output "Verified $($known.Count) player files. Missing: $($plan.Count). Identical: $unchanged. Preserved local settings: $preserved."
if ($CheckOnly) { Write-Output 'Preflight only. No files written.'; return }
foreach ($job in $plan) {
    [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($job.Destination))
    [IO.File]::Copy($job.Source, $job.Destination, $false)
    if ((Get-FileHash -LiteralPath $job.Destination -Algorithm SHA256).Hash -ne $job.Sha256) {
        throw "Copy failed verification: $($job.Destination)"
    }
}
Write-Output "Ready. 10 compile-time JARs, 5 test schematics and 33 runtime JARs per client: $($runtime -join ', ')."
