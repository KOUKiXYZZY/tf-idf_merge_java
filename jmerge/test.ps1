# ビルドしてテストを実行する。失敗があれば終了コード 1。
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
$jedit = Split-Path $root -Parent
& (Join-Path $root 'build.ps1')
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $jedit 'build\classes') + ';' + (Join-Path $jedit 'lib\*') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" -cp $cp jmerge.MergeTests
exit $LASTEXITCODE
