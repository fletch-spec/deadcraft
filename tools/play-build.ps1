# A build to play that stays as it is while work goes on: copies both mods out of their build folders, with a Play.cmd to start
# them, and a Play-50ms.cmd where the server seems 50 ms away, unevenly.
# It uses the dev client's own folder (fabric-client\run): the same worlds, settings and F6 notes. Only for this computer.
#   tools\play-build.ps1 -Name stage-1     then: out\play\stage-1\Play.cmd
param([Parameter(Mandatory)] [ValidatePattern('^[\w.-]+$')] [string] $Name)
$ErrorActionPreference = 'Stop'
$repo = Join-Path $PSScriptRoot '..' | Resolve-Path | ForEach-Object Path
$client = Join-Path $repo 'fabric-client'
$out = Join-Path $repo "out\play\$Name"
$server = Join-Path $repo 'fabric-server'
Push-Location $client
try { & .\gradlew.bat --offline -q playTogetherArgs; if ($LASTEXITCODE) { throw 'The client did not build.' } } finally { Pop-Location }
Push-Location $server
try { & .\gradlew.bat --offline -q jar; if ($LASTEXITCODE) { throw 'The server mod did not build.' } } finally { Pop-Location }
$jar = Get-ChildItem "$server\build\libs\deadcraft-server-*.jar" -Exclude '*-sources.jar' | Sort-Object LastWriteTime | Select-Object -Last 1
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory $out | Out-Null
Copy-Item -Recurse "$client\build\classes" "$out\classes"
Copy-Item -Recurse "$client\build\resources" "$out\resources"
Copy-Item $jar "$out\deadcraft-server.jar"
# Everything that names the build folder now names the copy. The arguments have their backslashes doubled.
$text = [IO.File]::ReadAllText("$client\.gradle\loom-cache\launch.cfg").Replace("$client\build\", "$out\").Replace("$client/build/".Replace('\', '/'), "$out/".Replace('\', '/'))
[IO.File]::WriteAllText("$out\launch.cfg", $text)
$text = [IO.File]::ReadAllText("$client\build\play-together\client.args").Replace("$client\build\".Replace('\', '\\'), "$out\".Replace('\', '\\')).Replace("$client\.gradle\loom-cache\launch.cfg".Replace('\', '\\'), "$out\launch.cfg".Replace('\', '\\'))
[IO.File]::WriteAllText("$out\client.args", $text)
if ($text.Contains("$client\build".Replace('\', '\\'))) { throw 'The copy still points into the build folder.' }
$java = (Get-Content "$client\build\play-together\java.txt") -replace 'java\.exe$', 'javaw.exe'
foreach ($start in @{ File = 'Play.cmd'; More = '' }, @{ File = 'Play-50ms.cmd'; More = ' -Ddeadcraft.delay=50 -Ddeadcraft.jitter=20' }) {
	Set-Content "$out\$($start.File)" "@echo off`r`nif not exist `"$client\run`" mkdir `"$client\run`"`r`ncd /d `"$client\run`"`r`nstart `"`" `"$java`" -Xmx4g `"-Dfabric.addMods=$out\deadcraft-server.jar`"$($start.More) `"@$out\client.args`" --username DeadcraftDev --gameDir . %*" -Encoding ascii
}
Write-Host "Ready: $out\Play.cmd"
