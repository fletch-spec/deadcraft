# Builds what players download, into dist\: Deadcraft-Setup.exe (the mods inside it) and the notices of what it's made from.
# Publishes nothing. Needs JDK 25 and the .NET 10 SDK.
#   tools\make-release.ps1 [-Offline]
param([switch] $Offline)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$dist = Join-Path $repo 'dist'
$flags = @(if ($Offline) { '--offline' })
foreach ($mod in 'fabric-client', 'fabric-server') {
	& "$repo\$mod\gradlew.bat" -p "$repo\$mod" @flags build
	if ($LASTEXITCODE) { throw "$mod did not build" }
}
New-Item -ItemType Directory -Force $dist | Out-Null
dotnet publish "$PSScriptRoot\setup" -c Release -o "$repo\tools\setup\bin\publish"
if ($LASTEXITCODE) { throw 'Setup did not build' }
Copy-Item "$repo\tools\setup\bin\publish\Deadcraft-Setup.exe" $dist
Copy-Item "$repo\LICENSE" "$dist\LICENSE.txt"
# Ours, the libraries', then what .NET and Skia say of their own parts.
$packages = if ($env:NUGET_PACKAGES) { $env:NUGET_PACKAGES } else { "$HOME\.nuget\packages" }
$parts = @("$repo\THIRD-PARTY-NOTICES.md", "$PSScriptRoot\setup\NOTICES.md")
foreach ($p in 'microsoft.netcore.app.runtime.win-x64', 'skiasharp.nativeassets.win32') {
	$notice = Get-ChildItem "$packages\$p\*\THIRD-PARTY-NOTICES.txt" | Sort-Object LastWriteTime | Select-Object -Last 1
	if (-not $notice) { throw "No notices from $p in $packages" }
	$parts += $notice.FullName
}
($parts | ForEach-Object { [IO.File]::ReadAllText($_) }) -join "`n`n----------------------------------------`n`n" | Set-Content -Encoding utf8 "$dist\THIRD-PARTY-NOTICES.txt"
Get-ChildItem $dist | ForEach-Object { '{0,-30} {1,8:N1} MB  {2}' -f $_.Name, ($_.Length / 1MB), (Get-FileHash $_.FullName).Hash }
