# Lance Minecraft 26.3 avec le mod dans build\run (dossier isolé) et joue le scénario de test.
param([switch]$CompileOnly, [switch]$Teintes, [switch]$Recap, [switch]$Pilote, [switch]$Abri, [switch]$Vente)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$mc = "$env:APPDATA\.minecraft"
$jdk = "$env:LOCALAPPDATA\Packages\Microsoft.4297127D64EC6_8wekyb3d8bbwe\LocalCache\Local\runtime\java-runtime-epsilon\windows-x64\java-runtime-epsilon\bin"
$j = Get-Content "$mc\versions\26.3\26.3.json" -Raw -Encoding utf8 | ConvertFrom-Json
$cp = @("$mc\versions\26.3\26.3.jar")
foreach ($l in $j.libraries) { $p = "$mc\libraries\$($l.downloads.artifact.path)"; if (($l.name -notmatch ':natives-(linux|macos|windows-)|:(linux|osx)-') -and (Test-Path $p)) { $cp += $p } }
$cp += (Get-ChildItem "$mc\libraries\io\netty\netty-codec-compression" -Recurse -Filter *.jar | Select-Object -Last 1).FullName
$fl = Get-ChildItem "$mc\versions\fabric-loader-0.20.1-1.21.8\*.json" | Get-Content -Raw | ConvertFrom-Json
foreach ($l in $fl.libraries) { $g, $a, $v = $l.name -split ':'; if ($a -ne 'intermediary') { $cp += "$mc\libraries\$($g -replace '\.', '\')\$a\$v\$a-$v.jar" } }
$cp = ($cp | Select-Object -Unique) -join ';'
New-Item -ItemType Directory -Force build\gametest, build\run\config\hideoutguide | Out-Null
& "$jdk\javac.exe" -encoding UTF-8 --release 25 -proc:none -cp "build\classes;$cp" -d build\gametest (Get-ChildItem src\gametest -Recurse -Filter *.java).FullName
if ($LASTEXITCODE) { throw 'compilation du test' }
Copy-Item src\gametest\*.json build\gametest
if (Test-Path src\gametest\assets) { Copy-Item src\gametest\assets build\gametest -Recurse -Force }
& "$jdk\jar.exe" --create --file build\hgtest.jar -C build\gametest .
if ($CompileOnly) { "test compilé"; return }
$utf8 = New-Object Text.UTF8Encoding $false
[IO.File]::WriteAllText("$PWD\build\run\options.txt", "resourcePacks:[`"vanilla`",`"file/09a8.zip`",`"file/4525.zip`",`"file/0ca1.zip`"]`nlang:fr_fr`npauseOnLostFocus:false`nonboardAccessibility:false`nskipMultiplayerWarning:true`ntutorialStep:none`nsoundCategory_master:0.0`nguiScale:3`n", $utf8)
[IO.File]::WriteAllText("$PWD\build\run\config\hideoutguide\items.json", (Get-Content src\gametest\items.json.txt -Raw -Encoding utf8), $utf8)
(Get-Content src\test\resources\waypoints-depart.json -Raw -Encoding utf8) | ForEach-Object { [IO.File]::WriteAllText("$PWD\build\run\config\hideoutguide\waypoints.json", $_, $utf8) }
New-Item -ItemType Directory -Force build\run\config\hideoutguide\en-ligne | Out-Null
Copy-Item src\gametest\api.json build\run\config\hideoutguide\en-ligne\fr.json
Copy-Item src\gametest\api.json build\run\config\hideoutguide\en-ligne\en.json
Copy-Item src\test\resources\progression-depart.json build\run\config\hideoutguide\progression.json
Copy-Item src\test\resources\depots-depart.json build\run\config\hideoutguide\depots.json
# Vraies annonces de quêtes, comme dans un ancien log.
Remove-Item build\run\config\hideoutguide\quetes.json, build\run\config\hideoutguide\conteneurs.json -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force build\run\logs | Out-Null
$gz = New-Object IO.Compression.GZipStream ([IO.File]::Create("$PWD\build\run\logs\2026-12-29-1.log.gz")), ([IO.Compression.CompressionMode]::Compress)
$raw = [IO.File]::ReadAllBytes("$PWD\src\test\resources\quetes.log"); $gz.Write($raw, 0, $raw.Length); $gz.Close()
# Vrai pack du serveur, pour voir ses icônes et ses textes.
New-Item -ItemType Directory -Force build\run\resourcepacks | Out-Null
$packs = Get-ChildItem "$env:APPDATA\games.qore.launcher\instances\qore-optimized-26-3\minecraft\downloads" -Recurse -File | Where-Object { $_.Name -match "^[0-9a-f]{40}$" } | Sort-Object Name -Unique
foreach ($p in $packs) { Copy-Item $p.FullName "build\run\resourcepacks\$($p.Name.Substring(0, 4)).zip" }
# Mods du profil Qore, pour vérifier la compatibilité (sauf triche, chat vocal et mod du serveur).
$extra = Get-ChildItem "$env:APPDATA\games.qore.launcher\instances\qore-optimized-26-3\minecraft\mods\*.jar" |
    Where-Object { $_.Name -notmatch "^(meteor|voicechat|qore-games|hideout-guide|hg-pilote|hg-carte3d)" } | ForEach-Object { ";" + $_.FullName }
if ($Pilote) { $extra = @($extra) + ";$PWD\build\hg-pilote-dev.jar" }
if (Test-Path ..\carte-3d\build\hg-carte3d-dev.jar) { $extra = @($extra) + ";$((Resolve-Path ..\carte-3d\build\hg-carte3d-dev.jar).Path)" }
$args2 = @("-Dhgtest.teintes=$Teintes", "-Dhgtest.recap=$Recap", "-Dhgtest.pilote=$Pilote", "-Dhgtest.abri=$Abri", "-Dhgtest.vente=$Vente", '-Xmx3G', '--enable-native-access=ALL-UNNAMED', '--add-exports', 'java.base/jdk.internal.misc=ALL-UNNAMED', '-Dstdout.encoding=UTF-8', '-Dhideoutguide.donnees=http://127.0.0.1:9/', '-Dhideoutguide.serveur=http://127.0.0.1:8787/decouvertes',
  "-Dfabric.addMods=$((Get-Item build\hideout-guide-*.jar).FullName);$PWD\build\hgtest.jar$(-join $extra)", '-cp', $cp, 'net.fabricmc.loader.impl.launch.knot.KnotClient',
  '--username', 'Testeur', '--version', '26.3', '--gameDir', "$PWD\build\run", '--assetsDir', "$env:USERPROFILE\.lunarclient\shared\assets",
  '--assetIndex', '34', '--uuid', '00000000000000000000000000000000', '--accessToken', '0', '--width', '1280', '--height', '720')
$ErrorActionPreference = 'Continue'
& "$jdk\java.exe" $args2 *> build\run\console.txt
"sortie du jeu : $LASTEXITCODE"
