$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$meta='D:\game\mc\version\meta'
$versionDir="$meta\versions\1.21.11-0.20.1"
$testDir=Join-Path (Resolve-Path build).Path ("local-smoke-"+[guid]::NewGuid())
$null=New-Item -ItemType Directory "$testDir/mods","$testDir/classes","$testDir/config/worldmind" -Force
javac -proc:none -encoding UTF-8 --release 21 -cp 'named.jar;fapi.jar;deps/*' -d "$testDir/classes" tests/LocalSmoke.java
jar cf "$testDir/smoke-named.jar" -C "$testDir/classes" . -C tests fabric.mod.json
java -jar t2.jar "$testDir/smoke-named.jar" "$testDir/mods/smoke.jar" mappings/mappings.tiny named intermediary named.jar fapi.jar --ignoreConflicts
Copy-Item 'run/mods/worldmind.jar','run/mods/fabric-api-0.141.5+1.21.11.jar' "$testDir/mods"
$config=Get-Content release/config.json -Raw | ConvertFrom-Json
$config.rules | ForEach-Object {$_.enabled=($_.event -eq 'mention'); if($_.enabled){$_.action='template';$_.text='LOCAL-SMOKE'}}
$config | ConvertTo-Json -Depth 30 | Set-Content "$testDir/config/worldmind/config.json" -Encoding utf8
$libraries=(Get-ChildItem "$meta\libraries" -Recurse -Filter '*.jar' | Where-Object {$_.Name -notlike 'fabric-loader*'}).FullName
$cp=@((Resolve-Path loader.jar).Path,"$versionDir\1.21.11-0.20.1.jar")+$libraries
$natives="$meta\natives\1.21.11-0.20.1"
Push-Location $testDir
try{
 java -Xmx2G "-Djava.library.path=$natives" -cp ($cp -join ';') net.fabricmc.loader.impl.launch.knot.KnotClient --username LocalSmoke --version 1.21.11 --gameDir $testDir --assetsDir "$meta\assets" --assetIndex 29 --accessToken 0 --userType legacy
}finally{Pop-Location}
if((Select-String -LiteralPath "$testDir/logs/latest.log" -SimpleMatch '[LocalSmoke] PASSED world').Count -ne 2){throw "Singleplayer smoke test did not pass twice. See $testDir/logs/latest.log"}
