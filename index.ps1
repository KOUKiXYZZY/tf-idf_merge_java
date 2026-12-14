# シンボル表を作る。
# 使い方: ./index.ps1 <symbols.db> [--jdk] [--jar <jar またはフォルダ>]... [--src <フォルダ>]... [--show <完全修飾名[#メンバー]>]...
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = & (Join-Path $root 'jdk.ps1')
if (-not (Test-Path (Join-Path $root 'build\classes\jedit\symbols\IndexTool.class'))) {
    & (Join-Path $root 'build.ps1')
}
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" -Xss64m -cp $cp jedit.symbols.IndexTool @args
