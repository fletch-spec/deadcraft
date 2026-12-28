# Has several real Minecraft clients play a match on this computer by themselves: one opens the world to the others,
# and one more, who isn't invited, tries to join.
# Their windows open on your screen; leave them be. Pictures and logs: fabric-client\build\play-together.
# -ServerJar: another build of the server mod than the newest.
# -OwnMap: on the map the world came with, as if /dhg map own had been typed, in place of Floating Islands.
# -Name: the folder for this run's pictures and logs, so runs with different names can go side by side.
# -Course: the players do the movement course together, in any world, with no stranger. tools\seen.py says how well each saw the others.
# -Fight: the players fight one another in a match, and bots with -Jvm '-Ddeadcraft.bots=2'; with no stranger. -OwnMap: on the ground.
# -Delay, -Jitter: a made-up distance between each player and the server, in ms: that much each way, and up to so much more, unevenly.
# -Alone: one client plays a plain match by itself: flies, breaks a statue and a machine, picks from the rolls.
#   tools\play-together.ps1 -World <a world folder made by Deadcraft-Setup map.zip --world folder> [-Players 4] [-Alone]
param([Parameter(Mandatory)] [string] $World, [int] $Players = 4, [int] $Minutes = 4, [switch] $Alone, [string[]] $Jvm = @(), [string] $Name = 'players', [string] $ServerJar, [switch] $OwnMap, [switch] $Course, [switch] $Fight, [int] $Delay = 0, [int] $Jitter = 0)
$ErrorActionPreference = 'Stop'
if ($Delay) { $Jvm += "-Ddeadcraft.delay=$Delay", "-Ddeadcraft.jitter=$Jitter" }
if ($Course) { $Jvm += '-Ddeadcraft.course=true' }
if ($Fight) { $Jvm += '-Ddeadcraft.fight=true' }
$client = Join-Path $PSScriptRoot '..\fabric-client' | Resolve-Path
$server = if ($ServerJar) { Get-Item -LiteralPath $ServerJar } else { Get-ChildItem (Join-Path $PSScriptRoot '..\fabric-server\build\libs\deadcraft-server-*.jar') -Exclude '*-sources.jar' | Sort-Object LastWriteTime | Select-Object -Last 1 }
if (-not $server) { throw 'Build fabric-server first.' }
$out = Join-Path $client 'build\play-together'
Push-Location $client
try { & .\gradlew.bat --offline -q playTogetherArgs; if ($LASTEXITCODE) { throw 'The client did not build.' } } finally { Pop-Location }
if (Test-Path $out\$Name) { Remove-Item -Recurse -Force $out\$Name }
$java = Get-Content $out\java.txt
$running = @(foreach ($i in 0..$(if ($Alone) { 0 } elseif ($Course -or $Fight) { $Players - 1 } else { $Players })) {
	$dir = New-Item -ItemType Directory -Force "$out\$Name\$i\mods"
	$dir = $dir.Parent.FullName
	Set-Content "$dir\options.txt" "version:5023`nonboardAccessibility:false`npauseOnLostFocus:false`nskipMultiplayerWarning:true`ntutorialStep:none`nrenderDistance:10`nmaxFps:60`nsoundCategory_master:0.0" -Encoding ascii
	# Player 0 comes from v0.2.4, with its key for dashing.
	if ($i -eq 0) { Add-Content "$dir\options.txt" 'key_key.deadcraft.dash:key.keyboard.left.alt' -Encoding ascii }
	# Player 1 hasn't seen the heroes on F8: that has to close by itself for them to fight.
	if (-not $Alone -and ($Course -or $Fight -or $i -ne 1)) { New-Item -ItemType Directory -Force "$dir\config" | Out-Null; New-Item -ItemType File "$dir\config\deadcraft-heroes-seen" | Out-Null }
	if ($i -eq 0) {
		Copy-Item $server "$dir\mods"
		New-Item -ItemType Directory "$dir\saves" | Out-Null
		Copy-Item -Recurse -LiteralPath $World "$dir\saves\match"
		# The scripts know the islands; only the city's own two leave the world to choose, which is the city.
		if ("$Jvm" -notmatch 'play=(city|whole)') { Set-Content "$dir\saves\match\deadcraft-islands.properties" "x=4096`ny=214`nz=0`nversion=0`nchosen=$(if ($OwnMap) { 'false' } else { 'true' })" -Encoding ascii }
		$role = if ($Alone) { 'alone' } else { 'host' }; $play = '--quickPlaySingleplayer', 'match'
	} else {
		$role = 'join'; $play = '--quickPlayMultiplayer', 'localhost:25565'
	}
	$heap = if ($i) { '-Xmx1500m' } else { '-Xmx3g' }
	Start-Process -PassThru -FilePath $java -WorkingDirectory $dir -RedirectStandardOutput "$dir\out.txt" -RedirectStandardError "$dir\err.txt" -ArgumentList (@($heap,
		"-Ddeadcraft.play=$role") + $Jvm + @( "-Ddeadcraft.index=$i", "-Ddeadcraft.players=$Players", "@$out\client.args") + $play + @('--username', $(if ($i -eq $Players -and -not $Alone) { 'Stranger' } else { "Tester$i" }), '--gameDir', '.', '--width', 854, '--height', 480))
	if ($i -eq 0 -and -not $Alone) {
		# The others can only join once the world is open.
		$until = (Get-Date).AddMinutes(3)
		while (-not (Select-String -Quiet -Path "$dir\out.txt" -Pattern 'can join, on port')) {
			if ((Get-Date) -gt $until) { Write-Host 'The world never opened.'; break }
			Start-Sleep 1
		}
	}
})
$running | Wait-Process -Timeout ($Minutes * 60) -ErrorAction SilentlyContinue
$running | Where-Object { -not $_.HasExited } | ForEach-Object { Write-Host "Player $($running.IndexOf($_)) was still running: stopped."; $_.Kill() }
Get-ChildItem "$out\$Name\*\out.txt" | ForEach-Object { Write-Host "== $($_.Directory.Name)"; Select-String -Path $_ -Pattern 'PLAY|/ERROR\]|deadcraft.*WARN|Deadcraft:' | ForEach-Object Line }
