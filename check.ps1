# 解決器の答えを javac の答えと突き合わせる（テスト用）。
# 使い方: ./check.ps1 <symbols.db> [--cp <クラスパス>] [--show <件数>] <.java またはフォルダ>...
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" -Xss64m -cp $cp jedit.resolve.JavacCheck @args
