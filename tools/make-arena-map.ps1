# Minecraft arena to Deadlock map: converts an export, compiles it, checks the result against the blocks, installs it.
#   In Minecraft (Deadcraft server mod):  /dhg arena export
#   .\tools\make-arena-map.ps1                    # the test arena, dhg_test_arena
#   .\tools\make-arena-map.ps1 my_arena           # another export
#   .\tools\make-arena-map.ps1 my_arena -NoInstall
# Needs CSDK 12 unpacked (see compile-map.ps1). Everyone who joins needs the .vpk it makes in their own Deadlock.
param(
    [string]$Name = 'dhg_test_arena',
    [string]$Csdk = 'C:\_tools\Reduced_CSDK_12',
    [string]$DeadlockDir = 'C:\Program Files (x86)\Steam\steamapps\common\Deadlock',
    [switch]$NoRamps,
    [switch]$NoInstall
)
$ErrorActionPreference = 'Stop'
$data = if ($env:DEADCRAFT_HOME) { $env:DEADCRAFT_HOME } else { Join-Path $env:USERPROFILE 'Deadcraft' }
$export = Join-Path $data "maps\$Name.json"
if (-not (Test-Path $export)) { throw "No export at $export. In Minecraft, run: /dhg arena export" }
$project = Join-Path $PSScriptRoot 'arena-map'
$options = @(if ($NoRamps) { '--no-ramps' })
$vmap = Join-Path $data "maps\$Name.vmap"
dotnet run --project $project -- $export -o $vmap @options
if ($LASTEXITCODE) { throw 'The export could not be converted.' }
& (Join-Path $PSScriptRoot 'compile-map.ps1') -Map $Name -Source $vmap -Csdk $Csdk -NoInstall
$vpk = Join-Path $Csdk "game\citadel_addons\deadcraft\maps\$Name.vpk"
dotnet run --project $project -- $export --check $vpk @options
if ($LASTEXITCODE) { throw "The compiled map doesn't match the blocks, so it was not installed." }
if ($NoInstall) { Write-Host "Compiled, not installed: $vpk"; return }
Copy-Item $vpk (Join-Path $DeadlockDir 'game\citadel\maps') -Force
Write-Host "Installed $Name.vpk. Start the server with: .\tools\run-server.ps1 -Map $Name"
