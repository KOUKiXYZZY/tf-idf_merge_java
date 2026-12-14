# 使う JDK の bin フォルダーを返す。JAVA_HOME があればそれ、なければ PATH の javac。
$ErrorActionPreference = 'Stop'
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
    return (Join-Path $env:JAVA_HOME 'bin')
}
$javac = Get-Command javac -ErrorAction SilentlyContinue
if ($javac) { return (Split-Path $javac.Source -Parent) }
throw 'JDK が見つかりません。JAVA_HOME を JDK（8 以上）のフォルダーに設定してください'
