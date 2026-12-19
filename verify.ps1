javac -proc:none -encoding UTF-8 --release 21 -cp 'deps/*' -d build/test src/Api.java src/Brain.java src/Config.java src/Journal.java Verify.java
if($LASTEXITCODE){throw 'compile'}
java -ea -cp 'deps/*;build/test' wordecho.Verify
