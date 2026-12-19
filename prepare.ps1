$ErrorActionPreference='Stop'
$base='D:\game\mc\version'
mkdir deps,api,release,src,resources,run,run/mods -Force
Copy-Item "$base\profiles\金高服务器\mods\fabric-api-0.141.5+1.21.11.jar" run/mods/
Copy-Item "$base\meta\libraries\net\fabricmc\*\*\*.jar","$base\meta\libraries\org\ow2\asm\*\*\*.jar" deps/
Get-ChildItem META-INF/libraries -Recurse -Filter *.jar | Copy-Item -Destination deps/
Copy-Item "$base\profiles\金高服务器\.fabric\remappedJars\minecraft-1.21.11-0.20.1\client-intermediary.jar" client.jar
jar xf run/mods/fabric-api-0.141.5+1.21.11.jar META-INF/jars
Push-Location api
Get-ChildItem ../META-INF/jars/*.jar | % {jar xf $_.FullName net}
jar cf ../api.jar net
Pop-Location
jar xf y2.jar mappings/mappings.tiny
java -jar t2.jar client.jar named.jar mappings/mappings.tiny intermediary named --ignoreConflicts
java -jar t2.jar api.jar fapi.jar mappings/mappings.tiny intermediary named client.jar --ignoreConflicts
