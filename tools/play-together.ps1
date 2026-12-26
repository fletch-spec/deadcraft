# Has several real Minecraft clients play a match on this computer by themselves: one opens the world to the others,
# and one more, who isn't invited, tries to join.
# Their windows open on your screen; leave them be. Pictures and logs: fabric-client\build\play-together.
#   tools\play-together.ps1 -World <a world folder made by Deadcraft-Setup map.zip --world folder> [-Players 4]
param([Parameter(Mandatory)] [string] $World, [int] $Players = 4, [int] $Minutes = 4)
$ErrorActionPreference = 'Stop'
$client = Join-Path $PSScriptRoot '..\fabric-client' | Resolve-Path
$server = Get-ChildItem (Join-Path $PSScriptRoot '..\fabric-server\build\libs\deadcraft-server-*.jar') -Exclude '*-sources.jar' | Sort-Object LastWriteTime | Select-Object -Last 1
if (-not $server) { throw 'Build fabric-server first.' }
$out = Join-Path $client 'build\play-together'
Push-Location $client
try { & .\gradlew.bat --offline -q playTogetherArgs; if ($LASTEXITCODE) { throw 'The client did not build.' } } finally { Pop-Location }
if (Test-Path $out\players) { Remove-Item -Recurse -Force $out\players }
$java = Get-Content $out\java.txt
$running = foreach ($i in 0..$Players) {
	$dir = New-Item -ItemType Directory -Force "$out\players\$i\mods"
	$dir = $dir.Parent.FullName
	Set-Content "$dir\options.txt" "onboardAccessibility:false`npauseOnLostFocus:false`nskipMultiplayerWarning:true`ntutorialStep:none`nrenderDistance:10`nmaxFps:60`nsoundCategory_master:0.0" -Encoding ascii
	if ($i -eq 0) {
		Copy-Item $server "$dir\mods"
		New-Item -ItemType Directory "$dir\saves" | Out-Null
		Copy-Item -Recurse -LiteralPath $World "$dir\saves\match"
		$role = 'host'; $play = '--quickPlaySingleplayer', 'match'
	} else {
		$role = 'join'; $play = '--quickPlayMultiplayer', 'localhost:25565'
	}
	$heap = if ($i) { '-Xmx1500m' } else { '-Xmx3g' }
	Start-Process -PassThru -FilePath $java -WorkingDirectory $dir -RedirectStandardOutput "$dir\out.txt" -RedirectStandardError "$dir\err.txt" -ArgumentList (@($heap,
		"-Ddeadcraft.play=$role", "-Ddeadcraft.index=$i", "-Ddeadcraft.players=$Players", "@$out\client.args") + $play + @('--username', $(if ($i -eq $Players) { 'Stranger' } else { "Tester$i" }), '--gameDir', '.', '--width', 854, '--height', 480))
	if ($i -eq 0) {
		# The others can only join once the world is open.
		$until = (Get-Date).AddMinutes(3)
		while (-not (Select-String -Quiet -Path "$dir\out.txt" -Pattern 'can join, on port')) {
			if ((Get-Date) -gt $until) { Write-Host 'The world never opened.'; break }
			Start-Sleep 1
		}
	}
}
$running | Wait-Process -Timeout ($Minutes * 60) -ErrorAction SilentlyContinue
$running | Where-Object { -not $_.HasExited } | ForEach-Object { Write-Host "Player $($running.IndexOf($_)) was still running: stopped."; $_.Kill() }
Get-ChildItem "$out\players\*\out.txt" | ForEach-Object { Write-Host "== $($_.Directory.Name)"; Select-String -Path $_ -Pattern 'PLAY|/ERROR\]|deadcraft.*WARN|Deadcraft:' | ForEach-Object Line }
