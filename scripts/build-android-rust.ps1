param(
    [switch]$Release,
    [string[]]$Targets = @("arm64-v8a", "x86_64")
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$coreDir = Join-Path $repoRoot "core"
$androidDir = Join-Path $repoRoot "android"
$jniLibsDir = Join-Path $androidDir "app\src\main\jniLibs"
$kotlinOutDir = Join-Path $androidDir "app\src\main\java"

$env:Path = "$env:USERPROFILE\.cargo\bin;$env:Path"
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$ndkDir = Get-ChildItem (Join-Path $sdk "ndk") -Directory | Sort-Object Name -Descending | Select-Object -First 1
if (-not $ndkDir) {
    throw "Android NDK not found under $sdk\ndk"
}
$env:ANDROID_NDK_HOME = $ndkDir.FullName
Write-Host "Using NDK: $env:ANDROID_NDK_HOME"

Push-Location $coreDir
try {
    # 1. Build Android shared libraries with cargo-ndk
    $ndkArgs = @("ndk", "--platform", "26", "-o", $jniLibsDir)
    foreach ($t in $Targets) {
        $ndkArgs += @("-t", $t)
    }
    $ndkArgs += @("build", "-p", "twitch-ffi")
    if ($Release) {
        $ndkArgs += "--release"
    }
    Write-Host "Running: cargo $($ndkArgs -join ' ')"
    & cargo @ndkArgs
    if ($LASTEXITCODE -ne 0) { throw "cargo ndk build failed" }

    # 2. Generate Kotlin UniFFI bindings
    # Release .so binaries strip non-exported metadata symbols (`strip = "symbols"`),
    # so in release mode we extract UniFFI metadata from the unstripped host cdylib.
    if ($Release) {
        Write-Host "Building unstripped host cdylib for UniFFI metadata extraction..."
        & cargo build -p twitch-ffi
        if ($LASTEXITCODE -ne 0) { throw "host cargo build failed" }
        $libPath = Join-Path $coreDir "target\debug\twitch_ffi.dll"
    } else {
        $firstAbi = $Targets[0]
        $libPath = Join-Path $jniLibsDir "$firstAbi\libtwitch_ffi.so"
    }
    if (-not (Test-Path $libPath)) {
        throw "Compiled library not found at $libPath"
    }
    Write-Host "Generating Kotlin bindings from $libPath"
    & cargo run -p twitch-ffi --features bindgen-cli --bin uniffi-bindgen -- generate --library $libPath --language kotlin --out-dir $kotlinOutDir
    if ($LASTEXITCODE -ne 0) { throw "uniffi-bindgen failed" }

    Write-Host "Successfully built Android Rust libs and Kotlin UniFFI bindings."
} finally {
    Pop-Location
}
