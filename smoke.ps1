param([switch]$newer)
$libs=(Get-ChildItem deps/*.jar | Where-Object {$_.Name -notlike 'fabric-loader*'}).FullName
$loader=if($newer){(Resolve-Path deps/fabric-loader*.jar).Path}else{(Resolve-Path loader.jar).Path}
$mc=(Resolve-Path META-INF/versions/*/*.jar).Path
Push-Location run
try{
 java -Xmx1500M "-Dfabric.gameJarPath=$mc" -cp "$loader;$mc;$($libs -join ';')" net.fabricmc.loader.impl.launch.knot.KnotServer nogui
}finally{Pop-Location}
