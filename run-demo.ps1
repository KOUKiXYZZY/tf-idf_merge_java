# ビルドして、samples/Calc.java を書き換えるサンプルを実行する。
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin'
$root = $PSScriptRoot
& (Join-Path $root 'build.ps1')
$cp = (Join-Path $root 'build\classes') + ';' + (Join-Path $root 'lib\*')
& "$jdk\java.exe" "-Dfile.encoding=UTF-8" -cp $cp jedit.demo.Demo (Join-Path $root 'samples\Calc.java')
