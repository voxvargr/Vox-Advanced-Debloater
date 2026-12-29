$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $root 'build\jvm-tests'
$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
New-Item -ItemType Directory -Force -Path $out | Out-Null
$sources = @('app\src\main\java\org\vox\vad\Rules.java', 'app\src\main\java\org\vox\vad\Storage.java', 'app\src\main\java\org\vox\vad\ShellReply.java', 'app\src\main\java\org\vox\vad\AdbProbe.java', 'tests\RulesTest.java', 'tests\AdbProbeTest.java')
$sources += @('app\src\main\java\org\vox\vad\TvPlan.java', 'app\src\main\java\org\vox\vad\TvWorkflow.java', 'app\src\main\java\org\vox\vad\SyncPush.java', 'tests\TvWorkflowTest.java')
$sources += @('app\src\main\java\org\vox\vad\DebloatStore.java', 'tests\DebloatStoreTest.java')
$sources += 'app\src\main\java\org\vox\vad\DeviceIdentity.java'
$sources = $sources | ForEach-Object { Join-Path $root $_ }
& $javac -encoding UTF-8 -d $out $sources
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
& $java -cp $out org.vox.vad.RulesTest
if ($LASTEXITCODE -ne 0) { throw 'Policy/parser checks failed' }
& $java -cp $out org.vox.vad.AdbProbeTest
if ($LASTEXITCODE -ne 0) { throw 'ADB probe checks failed' }
& $java -cp $out org.vox.vad.TvWorkflowTest
if ($LASTEXITCODE -ne 0) { throw 'TV workflow checks failed' }
& $java -cp $out org.vox.vad.DebloatStoreTest
if ($LASTEXITCODE -ne 0) { throw 'Debloat recovery storage checks failed' }
