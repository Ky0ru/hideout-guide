# Compile le mod avec le Java et les fichiers déjà installés par Minecraft (aucun téléchargement).
$ErrorActionPreference = 'Stop'
$mc = "$env:APPDATA\.minecraft"
$jdk = "$env:LOCALAPPDATA\Packages\Microsoft.4297127D64EC6_8wekyb3d8bbwe\LocalCache\Local\runtime\java-runtime-epsilon\windows-x64\java-runtime-epsilon\bin"
$game = "$mc\versions\26.3\26.3.jar"
foreach ($p in "$jdk\javac.exe", $game) { if (-not (Test-Path $p)) { throw "Introuvable : $p" } }
function Get-Lib($filter) {
    $f = Get-ChildItem "$mc\libraries" -Recurse -Filter $filter | Sort-Object LastWriteTime | Select-Object -Last 1
    if (-not $f) { throw "Bibliothèque introuvable : $filter" }
    $f.FullName
}
# Bibliothèques exactes de la version 26.3, puis Fabric Loader.
$manifest = Get-Content "$mc\versions\26.3\26.3.json" -Raw -Encoding utf8 | ConvertFrom-Json
$libs = @($manifest.libraries | ForEach-Object { $_.downloads.artifact.path } | Where-Object { $_ } |
    ForEach-Object { "$mc\libraries\$($_ -replace '/', '\')" } | Where-Object { Test-Path $_ })
$libs += 'fabric-loader-*.jar', 'sponge-mixin-*.jar' | ForEach-Object { Get-Lib $_ }
$cp = (@($game) + $libs) -join ';'
Set-Location $PSScriptRoot
# Les relevés faits en jeu depuis la dernière version entrent dans les données livrées (jamais la progression, les quêtes ni les repères).
$records = "$env:APPDATA\games.qore.launcher\instances\qore-optimized-26-3\minecraft\config\hideoutguide"
$tools = "$env:ProgramFiles\Git\usr\bin"
if ((Test-Path "$records\cartes\carte-4.map") -and (Test-Path "$tools\perl.exe")) {
    $path = $env:PATH
    $env:PATH = "$tools;$path"
    & "$tools\perl.exe" outils/exporte.pl ($records -replace '\\', '/') 4
    $env:PATH = $path
    if ($LASTEXITCODE) { throw "Échec de l'export des relevés" }
}
if (Test-Path build) { Remove-Item build -Recurse -Force }
New-Item -ItemType Directory build\classes, build\test | Out-Null
$src = Get-ChildItem src\main\java -Recurse -Filter *.java | ForEach-Object FullName
& "$jdk\javac.exe" -encoding UTF-8 --release 25 -proc:none -cp $cp -d build\classes $src
if ($LASTEXITCODE) { throw 'Échec de la compilation' }
& "$jdk\javac.exe" -encoding UTF-8 --release 25 -proc:none -cp "build\classes;$cp" -d build\test (Get-ChildItem src\test\java\*.java).FullName
if ($LASTEXITCODE) { throw 'Échec de la compilation des tests' }
# Tests indépendants, lancés en même temps ; chacun a son fichier de sortie.
$env:CLASSPATH = "build\test;build\classes;$cp"
New-Item -ItemType Directory -Force build\test\cartes | Out-Null
Copy-Item src\main\resources\cartes\bunker.txt build\test\cartes\
$runs = foreach ($t in Get-ChildItem src\test\java\*.java) {
    $p = Start-Process "$jdk\java.exe" "-Dstdout.encoding=UTF-8 $($t.BaseName)" -NoNewWindow -PassThru -RedirectStandardOutput "build\test\$($t.BaseName).txt" -RedirectStandardError "build\test\$($t.BaseName).err"
    $null = $p.Handle
    [pscustomobject]@{ Name = $t.BaseName; Process = $p }
}
$failed = @()
foreach ($r in $runs) {
    $r.Process.WaitForExit()
    $out = Get-Content "build\test\$($r.Name).txt" -Encoding utf8
    if ($r.Process.ExitCode) { $failed += $r.Name; $out; Get-Content "build\test\$($r.Name).err" -Encoding utf8 } else { $out | Where-Object { $_ -match 'ok  ' } }
}
$env:CLASSPATH = $null
if ($failed) { throw "Tests en échec : $($failed -join ', ')" }
Copy-Item src\main\resources\* build\classes -Recurse
# Fabric Loader exigé : fixe, un changement de version du mod ne doit pas y toucher (sinon le jeu ne démarre pas).
if ((Get-Content src\main\resources\fabric.mod.json -Raw | ConvertFrom-Json).depends.fabricloader -ne ">=0.19.0") { throw "Fabric Loader exigé modifié" }
& "$jdk\jar.exe" --create --file build\hideout-guide-0.22.0.jar -C build\classes .
if ($LASTEXITCODE) { throw 'Échec de la création du jar' }
Write-Output 'OK : build\hideout-guide-0.22.0.jar'
