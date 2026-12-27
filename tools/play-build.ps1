# A build to play that stays as it is while work goes on: copies the client out of its build folder, with a Play.cmd to start it.
# It uses the dev client's own folder (fabric-client\run): the same worlds, settings and F6 notes. Only for this computer.
#   tools\play-build.ps1 -Name stage-1     then: out\play\stage-1\Play.cmd
param([Parameter(Mandatory)] [ValidatePattern('^[\w.-]+$')] [string] $Name)
$ErrorActionPreference = 'Stop'
$repo = Join-Path $PSScriptRoot '..' | Resolve-Path | ForEach-Object Path
$client = Join-Path $repo 'fabric-client'
$out = Join-Path $repo "out\play\$Name"
Push-Location $client
try { & .\gradlew.bat --offline -q playTogetherArgs; if ($LASTEXITCODE) { throw 'The client did not build.' } } finally { Pop-Location }
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory $out | Out-Null
Copy-Item -Recurse "$client\build\classes" "$out\classes"
Copy-Item -Recurse "$client\build\resources" "$out\resources"
# Everything that names the build folder now names the copy. The arguments have their backslashes doubled.
$text = [IO.File]::ReadAllText("$client\.gradle\loom-cache\launch.cfg").Replace("$client\build\", "$out\").Replace("$client/build/".Replace('\', '/'), "$out/".Replace('\', '/'))
[IO.File]::WriteAllText("$out\launch.cfg", $text)
$text = [IO.File]::ReadAllText("$client\build\play-together\client.args").Replace("$client\build\".Replace('\', '\\'), "$out\".Replace('\', '\\')).Replace("$client\.gradle\loom-cache\launch.cfg".Replace('\', '\\'), "$out\launch.cfg".Replace('\', '\\'))
[IO.File]::WriteAllText("$out\client.args", $text)
if ($text.Contains("$client\build".Replace('\', '\\'))) { throw 'The copy still points into the build folder.' }
$java = (Get-Content "$client\build\play-together\java.txt") -replace 'java\.exe$', 'javaw.exe'
Set-Content "$out\Play.cmd" "@echo off`r`nif not exist `"$client\run`" mkdir `"$client\run`"`r`ncd /d `"$client\run`"`r`nstart `"`" `"$java`" -Xmx4g `"@$out\client.args`" --username DeadcraftDev --gameDir . %*" -Encoding ascii
Write-Host "Ready: $out\Play.cmd"
