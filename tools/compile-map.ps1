# Compile a Hammer map with CSDK 12's bin_cs2 resourcecompiler and install it into Deadlock.
# Hammer's own Build Map (F9) fails in CSDK 12 with a particleslib schema mismatch; this works.
#   .\tools\compile-map.ps1                     # maps\deadcraft_void.vmap
#   .\tools\compile-map.ps1 -Map other_map
param(
    [string]$Map = 'deadcraft_void',
    [string]$Csdk = 'C:\_tools\Reduced_CSDK_12',
    [string]$DeadlockDir = 'C:\Program Files (x86)\Steam\steamapps\common\Deadlock',
    [string]$Source,     # the .vmap, if it isn't maps\<Map>.vmap (make-arena-map.ps1)
    [switch]$NoInstall   # leave the .vpk in the CSDK folder
)
$ErrorActionPreference = 'Stop'
$repo = Resolve-Path (Join-Path $PSScriptRoot '..')
$compiler = Join-Path $Csdk 'game\bin_cs2\win64\resourcecompiler.exe'
if (-not (Test-Path $compiler)) { throw "CSDK 12 isn't at $Csdk. Unpack Reduced_CSDK_12.zip there, or say where it is with -Csdk." }
if (-not $Source) { $Source = Join-Path $repo "maps\$Map.vmap" }
$content = Join-Path $Csdk "content\citadel_addons\deadcraft\maps\$Map.vmap"
# The map source lives in the repo; the compiler needs it inside the CSDK's content tree.
New-Item -ItemType Directory -Force (Split-Path $content) | Out-Null
Copy-Item $Source $content -Force
# Always a clean full build: the compiler otherwise skips an unchanged map and keeps stale outputs.
Remove-Item (Join-Path $Csdk "game\citadel_addons\deadcraft\maps\$Map*") -Recurse -Force -ErrorAction SilentlyContinue
# No -vis: visibility data built from a single floor slab covered only a thin layer above it, so
# Deadlock did not send clients the colliders higher up (docs/m4-report.md). Without it nothing is culled.
& $compiler -retail -breakpad -nompi -nop4 -fshallow -world -phys `
    -outroot (Join-Path $Csdk 'game') -i $content
if ($LASTEXITCODE) { throw "resourcecompiler failed ($LASTEXITCODE)" }
$vpk = Join-Path $Csdk "game\citadel_addons\deadcraft\maps\$Map.vpk"
if ($NoInstall) { return }
Copy-Item $vpk (Join-Path $DeadlockDir 'game\citadel\maps') -Force
Write-Host "Installed $Map.vpk. Start the server with: .\tools\run-server.ps1 -Map $Map"
