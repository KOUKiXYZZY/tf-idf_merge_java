# jedit をビルドしてから jmerge をビルドする。
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
$jedit = Split-Path $root -Parent
& (Join-Path $jedit 'build.ps1')
$out = Join-Path $root 'build\classes'
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force $out | Out-Null
$cp = (Join-Path $jedit 'build\classes') + ';' + (Join-Path $jedit 'lib\*') + ';' + (Join-Path $root 'lib\*')
$sources = Get-ChildItem (Join-Path $root 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$jdk\javac.exe" -encoding UTF-8 -Xlint:-options -d $out -cp $cp $sources
if ($LASTEXITCODE -ne 0) { throw 'jmerge: compile failed' }
