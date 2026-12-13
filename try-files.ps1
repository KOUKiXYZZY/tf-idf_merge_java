# 実際の Java ファイルで解析・往復・書き換えを試す（読むだけで、書き戻さない）。
# 使い方: ./try-files.ps1 <フォルダ / .java / .zip> ... [--limit=N]
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
if (-not (Test-Path (Join-Path $root 'build\classes\jedit\demo\TryFiles.class'))) {
    & (Join-Path $root 'build.ps1')
}
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" -Xss64m -cp $cp jedit.demo.TryFiles @args
