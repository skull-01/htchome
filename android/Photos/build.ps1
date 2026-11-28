# Builds and signs the HTC Home Photos widget APK without Gradle.
#
#   powershell -File build.ps1                       # signs with the Android debug key
#   powershell -File build.ps1 -KeyStore my.jks -KeyAlias me -KeyPassFile pass.txt
#
# Needs JDK 17+ and the Android SDK (platforms;android-31, build-tools;34.0.0).
# Output: out\HTCHomePhotos.apk
param(
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }),
    [string]$KeyStore = "$env:USERPROFILE\.android\debug.keystore",
    [string]$KeyAlias = 'androiddebugkey',
    [string]$KeyPassFile = ''
)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$bt = "$Sdk\build-tools\34.0.0"
$jar = "$Sdk\platforms\android-31\android.jar"
$out = "$root\out"
$gen = "$out\gen"
foreach ($p in $bt, $jar) { if (-not (Test-Path $p)) { throw "Missing $p - install platforms;android-31 and build-tools;34.0.0" } }

Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $out, $gen, "$out\classes" | Out-Null

# One frame layout per change interval (AdapterViewFlipper's interval can't be set through RemoteViews).
$tpl = Get-Content "$root\templates\widget_frame.xml" -Raw
foreach ($s in 5, 10, 30, 60) {
    [IO.File]::WriteAllText("$root\res\layout\widget_frame_$s.xml",
        $tpl.Replace('{MS}', [string]($s * 1000)).Replace('{SEC}', [string]$s),
        (New-Object Text.UTF8Encoding $false))
}

& "$bt\aapt2.exe" compile --dir "$root\res" -o "$out\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 compile failed' }
& "$bt\aapt2.exe" link -o "$out\base.apk" -I $jar --manifest "$root\AndroidManifest.xml" `
    --java $gen --min-sdk-version 29 --target-sdk-version 31 --version-code 1 --version-name 1.0 "$out\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 link failed' }

# Note: d8 (R8 8.2) crashes on anonymous inner classes compiled by JDK 21 javac, and android.jar
# has no LambdaMetafactory, so the sources use named classes instead of anonymous ones / lambdas.
$srcs = @(Get-ChildItem -Recurse "$root\src", $gen -Filter *.java | ForEach-Object FullName)
& javac -source 8 -target 8 -nowarn -Xlint:-options -encoding UTF-8 -bootclasspath $jar -d "$out\classes" @srcs
if ($LASTEXITCODE) { throw 'javac failed' }

& jar cf "$out\classes.jar" -C "$out\classes" .
if ($LASTEXITCODE) { throw 'jar failed' }
& "$bt\d8.bat" --release --min-api 29 --lib $jar --output $out "$out\classes.jar"
if ($LASTEXITCODE) { throw 'd8 failed' }

Push-Location $out
& jar uf base.apk classes.dex
Pop-Location
if ($LASTEXITCODE) { throw 'adding dex failed' }

& "$bt\zipalign.exe" -f -p 4 "$out\base.apk" "$out\aligned.apk"
if ($LASTEXITCODE) { throw 'zipalign failed' }

if (-not (Test-Path $KeyStore)) {
    if ($KeyAlias -ne 'androiddebugkey') { throw "Keystore not found: $KeyStore" }
    New-Item -ItemType Directory -Force (Split-Path $KeyStore) | Out-Null
    & keytool -genkeypair -keystore $KeyStore -alias androiddebugkey -storepass android -keypass android `
        -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Android Debug,O=Android,C=US'
}
$pw = if ($KeyPassFile) { (Get-Content $KeyPassFile | Select-Object -First 1).Trim() } else { 'android' }
& "$bt\apksigner.bat" sign --ks $KeyStore --ks-key-alias $KeyAlias --ks-pass "pass:$pw" `
    --key-pass "pass:$pw" --out "$out\HTCHomePhotos.apk" "$out\aligned.apk"
if ($LASTEXITCODE) { throw 'apksigner failed' }
Write-Host "Built $out\HTCHomePhotos.apk"
