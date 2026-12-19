$ErrorActionPreference='Stop'
node editor.cjs
if($LASTEXITCODE){throw 'editor'}
$version=(Get-Content resources/fabric.mod.json -Raw | ConvertFrom-Json).version
$out="build/"+[guid]::NewGuid()
New-Item -ItemType Directory -Path $out -Force | Out-Null
javac -proc:none -encoding UTF-8 --release 21 --add-modules jdk.httpserver -cp 'named.jar;fapi.jar;deps/*' -d $out (Get-ChildItem src/*.java).FullName
if($LASTEXITCODE){throw 'compile'}
jar cf "$out-dev.jar" -C $out . -C resources .
if($LASTEXITCODE){throw 'jar'}
java -jar t2.jar "$out-dev.jar" "$out.jar" mappings/mappings.tiny named intermediary named.jar fapi.jar --ignoreConflicts
if($LASTEXITCODE){throw 'remap'}
Copy-Item "$out.jar" "release/WordEcho-$version+1.21.11.jar"
Copy-Item "$out.jar" run/mods/wordecho.jar
