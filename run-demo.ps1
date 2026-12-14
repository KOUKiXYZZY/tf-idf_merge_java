# ビルドして、samples/Calc.java を書き換えるサンプルを実行する。
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = & (Join-Path $root 'jdk.ps1')
& (Join-Path $root 'build.ps1')
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" "-Dfile.encoding=UTF-8" -cp $cp jedit.demo.Demo (Join-Path $root 'samples\Calc.java')
