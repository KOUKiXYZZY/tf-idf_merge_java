# 実際の Java ファイルで解析・往復・書き換えを試す（読むだけで、書き戻さない）。
# 使い方: ./try-files.ps1 <フォルダ / .java / .zip> ... [--limit=N]
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = & (Join-Path $root 'jdk.ps1')
if (-not (Test-Path (Join-Path $root 'build\classes\jedit\demo\TryFiles.class'))) {
    & (Join-Path $root 'build.ps1')
}
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" -Xss64m -cp $cp jedit.demo.TryFiles @args
