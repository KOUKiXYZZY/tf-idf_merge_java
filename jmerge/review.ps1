# 手動でマージしたファイルのフォルダーをまとめて調べる（読むだけ）。
# 使い方: ./review.ps1 <left のフォルダー> <right のフォルダー> <手動マージのフォルダー>
#         [--encoding=MS932] [--csv=出力先.csv] [--low=0.2] [--margin=0.1] [--comments]
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
$jedit = Split-Path $root -Parent
if (-not (Test-Path (Join-Path $root 'build\classes\jmerge\FolderReview.class'))) {
    & (Join-Path $root 'build.ps1')
}
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $jedit 'build\classes') + ';' + (Join-Path $jedit 'lib\*') + ';' + (Join-Path $root 'lib\*')
[Console]::OutputEncoding = [Text.Encoding]::UTF8
& "$jdk\java.exe" -Xss64m -cp $cp jmerge.FolderReview @args
exit $LASTEXITCODE
