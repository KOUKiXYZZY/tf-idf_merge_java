# ビルドしてテストを実行する。失敗があれば終了コード 1。
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jedit = Split-Path $root -Parent
$jdk = & (Join-Path $jedit 'jdk.ps1')
& (Join-Path $root 'build.ps1')
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $jedit 'build\classes') + ';' + (Join-Path $jedit 'lib\*') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" -cp $cp jmerge.MergeTests
exit $LASTEXITCODE
