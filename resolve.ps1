# シンボル表を使ってソースを解き、解決できた割合を表示する。
# 使い方: ./resolve.ps1 <symbols.db> [--calls] <.java またはフォルダ>...
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = & (Join-Path $root 'jdk.ps1')
if (-not (Test-Path (Join-Path $root 'build\classes\jedit\resolve\ResolveTool.class'))) {
    & (Join-Path $root 'build.ps1')
}
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" -Xss64m -cp $cp jedit.resolve.ResolveTool @args
