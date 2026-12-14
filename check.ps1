# 解決器の答えを javac の答えと突き合わせる（テスト用）。
# 使い方: ./check.ps1 <symbols.db> [--cp <クラスパス>] [--show <件数>] <.java またはフォルダ>...
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = & (Join-Path $root 'jdk.ps1')
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
$tools = Join-Path (Split-Path $jdk -Parent) 'lib\tools.jar'
if (Test-Path $tools) { $cp = $cp + ';' + $tools } # JDK 8 では javac の API が tools.jar にある
& "$jdk\java.exe" -Xss64m -cp $cp jedit.resolve.JavacCheck @args
