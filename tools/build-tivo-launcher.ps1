$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$revision = '2e51b2920d3c1162cdc1cbbcb760ff745a34e29a'
$upstream = Join-Path $root 'build\upstream\cleanyourtv'
if (-not (Test-Path -LiteralPath (Join-Path $upstream '.git'))) {
    & git clone --filter=blob:none --sparse https://github.com/Gathin23/cleanyourtv.git $upstream
    if ($LASTEXITCODE -ne 0) { throw 'Upstream checkout failed' }
    & git -C $upstream sparse-checkout set launcher examples/tivo-stream-4k
    if ($LASTEXITCODE -ne 0) { throw 'Sparse checkout failed' }
}
& git -C $upstream checkout --detach $revision
if ($LASTEXITCODE -ne 0) { throw 'Pinned source revision unavailable' }
if ((& git -C $upstream rev-parse HEAD) -ne $revision) { throw 'Wrong upstream revision' }
if (& git -C $upstream status --porcelain) { throw 'Upstream contains local changes; preserve and inspect them' }
$work = Join-Path $root 'build\launcher-tivo'
New-Item -ItemType Directory -Force $work | Out-Null
Get-ChildItem -LiteralPath (Join-Path $upstream 'launcher') -Force | ForEach-Object {
    Copy-Item -LiteralPath $_.FullName -Destination $work -Recurse -Force
}
$manifest = Join-Path $work 'app\src\main\AndroidManifest.xml'
$xml = [xml](Get-Content -LiteralPath $manifest -Raw)
$namespaces = New-Object System.Xml.XmlNamespaceManager($xml.NameTable)
$namespaces.AddNamespace('android', 'http://schemas.android.com/apk/res/android')
# TiVo removes sideloaded apps advertising HOME. Keep Leanback launchability and use
# upstream's opt-in stock_home_redirect service; the original launcher stays intact.
$filters = $xml.SelectNodes('//application/activity[@android:name=".MainActivity"]/intent-filter[category[@android:name="android.intent.category.HOME"]]', $namespaces)
if ($filters.Count -ne 1) { throw 'Unexpected upstream Home filter' }
foreach ($filter in $filters) { [void]$filter.ParentNode.RemoveChild($filter) }
$xml.Save($manifest)
$config = Join-Path $work 'app\src\main\res\values\config.xml'
$text = Get-Content -LiteralPath $config -Raw
$text = $text.Replace('<string name="stock_home_redirect" translatable="false"></string>', '<string name="stock_home_redirect" translatable="false">com.google.android.tvlauncher</string>')
$text = $text.Replace('<bool name="show_inputs_pill">true</bool>', '<bool name="show_inputs_pill">false</bool>')
if (-not $text.Contains('false</bool>') -or -not $text.Contains('>com.google.android.tvlauncher</string>')) { throw 'Config patch failed' }
[System.IO.File]::WriteAllText($config, $text, [System.Text.UTF8Encoding]::new($false))
Push-Location $work
try {
    & .\gradlew.bat testReleaseUnitTest lintRelease assembleRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Launcher checks/build failed' }
} finally { Pop-Location }
$apk = Join-Path $work 'app\build\outputs\apk\release\app-release.apk'
if ((Get-Item -LiteralPath $apk).Length -gt 655360) { throw 'Upstream launcher size gate exceeded' }
$assets = Join-Path $root 'app\src\main\assets'
New-Item -ItemType Directory -Force $assets | Out-Null
Copy-Item -LiteralPath $apk -Destination (Join-Path $assets 'cleanyourtv-tivo.apk') -Force
Copy-Item -LiteralPath (Join-Path $upstream 'LICENSE') -Destination (Join-Path $assets 'cleanyourtv-LICENSE.txt') -Force
Copy-Item -LiteralPath (Join-Path $upstream 'launcher\FONT-LICENSE-OFL.txt') -Destination $assets -Force
Copy-Item -LiteralPath (Join-Path $upstream 'launcher\ICONS-LICENSE-FLUENT-EMOJI.txt') -Destination $assets -Force
Get-FileHash -LiteralPath (Join-Path $assets 'cleanyourtv-tivo.apk') -Algorithm SHA256 | Format-List Hash,Path
