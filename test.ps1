# ビルドしてテストを実行する。失敗があれば終了コード 1。
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
& (Join-Path $root 'build.ps1')
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
Push-Location $root
try {
    & "$jdk\java.exe" -cp $cp jedit.EditTests
    $edit = $LASTEXITCODE
    & "$jdk\java.exe" -cp $cp jedit.resolve.ResolveTests
    $resolve = $LASTEXITCODE
    if ($edit -ne 0 -or $resolve -ne 0) { exit 1 }
    exit 0
} finally {
    Pop-Location
}
