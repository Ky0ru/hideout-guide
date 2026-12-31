# Met à jour la base commune du projet avec ce que TON jeu a relevé. Avec -Api : ajoute aussi les prix officiels (accord de Qore Games nécessaire).
# N'envoie rien en ligne : vérifie le résultat, puis publie-le toi-même.
param([switch]$Api)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not (Test-Path build\classes)) { throw 'Lance build.ps1 avant.' }
$jdk = "$env:LOCALAPPDATA\Packages\Microsoft.4297127D64EC6_8wekyb3d8bbwe\LocalCache\Local\runtime\java-runtime-epsilon\windows-x64\java-runtime-epsilon\bin"
$gson = (Get-ChildItem "$env:APPDATA\.minecraft\libraries\com\google\code\gson\gson" -Recurse -Filter gson-*.jar | Sort-Object LastWriteTime | Select-Object -Last 1).FullName
$config = "$env:APPDATA\games.qore.launcher\instances\qore-optimized-26-3\minecraft\config\hideoutguide"
& "$jdk\java.exe" '-Dstdout.encoding=UTF-8' -cp "build\classes;$gson" src\outils\Publier.java $config src\main\resources\donnees $(if ($Api) { 'api' })
if ($LASTEXITCODE) { throw 'Mise à jour interrompue' }
