# パーサを生成し、全ソースを build/classes にコンパイルする。
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
$antlr = Join-Path $root 'lib\antlr-4.13.2-complete.jar'
$gen = Join-Path $root 'build\gen\jedit\parser'
$classes = Join-Path $root 'build\classes'

New-Item -ItemType Directory -Force $gen, $classes | Out-Null

& "$jdk\java.exe" -jar $antlr -package jedit.parser -Xexact-output-dir -o $gen `
    (Join-Path $root 'grammar\JavaLexer.g4') (Join-Path $root 'grammar\JavaParser.g4')
if ($LASTEXITCODE -ne 0) { throw 'ANTLR によるパーサ生成に失敗しました' }

$sources = Get-ChildItem -Recurse -Filter *.java (Join-Path $root 'build\gen'), (Join-Path $root 'src') |
    ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' }
$argFile = Join-Path $root 'build\sources.txt'
Set-Content -Path $argFile -Value $sources -Encoding ascii

& "$jdk\javac.exe" -encoding UTF-8 -nowarn -d $classes -cp (Join-Path $root 'lib\*') "@$argFile"
if ($LASTEXITCODE -ne 0) { throw 'コンパイルに失敗しました' }
