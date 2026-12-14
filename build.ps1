# 全ソースを build/classes にコンパイルする（JDK 8 以上。Java 8 の文法と API だけを使っている）。
# パーサは生成済みのもの（src/generated/java）を使う。文法（grammar/*.g4）を変えたときだけ
#   ./build.ps1 -Generate
# で作り直す（ANTLR 4.13.2 のツールは Java 11 以上が必要）。
param([switch]$Generate)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = & (Join-Path $root 'jdk.ps1')
$gen = Join-Path $root 'src\generated\java\jedit\parser'
$classes = Join-Path $root 'build\classes'

if ($Generate) {
    $antlr = Join-Path $root 'lib\antlr-4.13.2-complete.jar'
    Push-Location (Join-Path $root 'grammar')
    try {
        & "$jdk\java.exe" -jar $antlr -package jedit.parser -Xexact-output-dir -o $gen JavaLexer.g4 JavaParser.g4
        if ($LASTEXITCODE -ne 0) { throw 'ANTLR によるパーサ生成に失敗しました（Java 11 以上が必要です）' }
    } finally {
        Pop-Location
    }
    Get-ChildItem $gen -Include *.interp, *.tokens -Recurse | Remove-Item
}

if (Test-Path $classes) { Remove-Item $classes -Recurse -Force }
New-Item -ItemType Directory -Force $classes | Out-Null
$sources = Get-ChildItem -Recurse -Filter *.java (Join-Path $root 'src') |
    ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' }
$argFile = Join-Path $root 'build\sources.txt'
Set-Content -Path $argFile -Value $sources -Encoding ascii

# JDK 8 では、テスト用の JavacCheck が使う javac の API（com.sun.source）が tools.jar にある
$cp = Join-Path $root 'lib\*'
$tools = Join-Path (Split-Path $jdk -Parent) 'lib\tools.jar'
if (Test-Path $tools) { $cp = $cp + ';' + $tools }

& "$jdk\javac.exe" -source 8 -target 8 -encoding UTF-8 -nowarn -Xlint:-options -d $classes -cp $cp "@$argFile"
if ($LASTEXITCODE -ne 0) { throw 'コンパイルに失敗しました' }
