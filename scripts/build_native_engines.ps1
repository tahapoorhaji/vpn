param(
    [string]$GoBin = "C:\Users\Taha\.gemini\antigravity\scratch\vega-tools\go\bin",
    [string]$NdkDir = "C:\Android\ndk\28.2.13676358",
    [string[]]$Engines = @("awg", "xray", "singbox", "arman", "openvpn")
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$Src = Join-Path $Root "third_party\src"
$env:PATH = "$GoBin;$env:PATH"
$env:ANDROID_HOME = "C:\Android"
$env:ANDROID_NDK_HOME = $NdkDir
$env:GOMAXPROCS = "2"
$env:GOGC = "50"
$env:GOMEMLIMIT = "2000MiB"
$env:GOPROXY = "direct"
$env:GOSUMDB = "off"

$ClangBin = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin"

$Abis = @(
    @{ abi = "arm64-v8a"; goarch = "arm64"; cc = "$ClangBin\aarch64-linux-android26-clang.cmd"; goarm = "" },
    @{ abi = "armeabi-v7a"; goarch = "arm"; cc = "$ClangBin\armv7a-linux-androideabi26-clang.cmd"; goarm = "7" },
    @{ abi = "x86_64"; goarch = "amd64"; cc = "$ClangBin\x86_64-linux-android26-clang.cmd"; goarm = "" }
)

if ($Engines -contains "awg") {
    Write-Host "=== Building isolated libawg-go.so (AmneziaWG) ==="
    $AwgDir = Join-Path $Src "amneziawg-go"
    $BuildPkg = Join-Path $AwgDir "vega_awg_jni"
    New-Item -ItemType Directory -Force -Path $BuildPkg | Out-Null
    Copy-Item (Join-Path $Root "third_party\patches\amneziawg\awg_jni.go") $BuildPkg -Force
    Copy-Item (Join-Path $Root "third_party\patches\amneziawg\awg_jni_exports.c") $BuildPkg -Force

    foreach ($t in $Abis) {
        $outDir = Join-Path $Root "engine\amneziawg\src\main\jniLibs\$($t.abi)"
        New-Item -ItemType Directory -Force -Path $outDir | Out-Null
        $outSo = Join-Path $outDir "libawg-go.so"
        Write-Host "  -> $($t.abi)..."
        $env:GOOS = "android"
        $env:GOARCH = $t.goarch
        if ($t.goarm) { $env:GOARM = $t.goarm } else { Remove-Item Env:GOARM -ErrorAction SilentlyContinue }
        $env:CGO_ENABLED = "1"
        $env:CC = $t.cc
        $env:CGO_LDFLAGS = "-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -llog"
        Push-Location $AwgDir
        try {
            & go build -buildmode=c-shared -trimpath -ldflags="-s -w -extldflags=-Wl,-z,max-page-size=16384" -o $outSo ./vega_awg_jni
            if ($LASTEXITCODE -ne 0) { throw "Failed building libawg-go.so for $($t.abi)" }
            Remove-Item (Join-Path $outDir "libawg-go.h") -ErrorAction SilentlyContinue
        } finally {
            Pop-Location
        }
    }
    Write-Host "DONE libawg-go.so"
}

if ($Engines -contains "singbox") {
    Write-Host "=== Building sing-box libbox.aar ==="
    $SbDir = Join-Path $Src "sing-box"
    $env:CGO_LDFLAGS = "-Wl,-z,max-page-size=16384"
    & go install github.com/sagernet/gomobile/cmd/gomobile@v0.1.13
    & go install github.com/sagernet/gomobile/cmd/gobind@v0.1.13
    $goPath = (& go env GOPATH).Trim()
    $env:PATH = "$goPath\bin;$env:PATH"
    Push-Location $SbDir
    try {
        & gomobile init
        $outAar = Join-Path $Root "engine\singbox\libs\libbox.aar"
        New-Item -ItemType Directory -Force -Path (Split-Path $outAar) | Out-Null
        & gomobile bind -v -target="android/arm64,android/arm,android/amd64" -androidapi 26 -trimpath `
            -tags="with_gvisor,with_quic,with_dhcp,with_wireguard,with_ech,with_utls,with_reality_server" `
            -ldflags="-s -w -checklinkname=0 -X 'github.com/sagernet/sing-box/constant.Version=1.14.10'" `
            -o $outAar ./experimental/libbox
        if ($LASTEXITCODE -ne 0) { throw "Failed building libbox.aar" }
    } finally {
        Pop-Location
    }
    Write-Host "DONE libbox.aar"
}

if ($Engines -contains "xray") {
    Write-Host "=== Building slim Xray-core libv2ray.aar ==="
    $XrayLite = Join-Path $Src "AndroidLibXrayLite"
    $goPath = (& go env GOPATH).Trim()
    $env:PATH = "$goPath\bin;$env:PATH"
    $env:CGO_LDFLAGS = "-Wl,-z,max-page-size=16384"
    Push-Location $XrayLite
    try {
        $outAar = Join-Path $Root "engine\xray\libs\libv2ray.aar"
        New-Item -ItemType Directory -Force -Path (Split-Path $outAar) | Out-Null
        & gomobile bind -v -target="android/arm64,android/arm,android/amd64" -androidapi 26 -trimpath `
            -ldflags="-s -w -buildid=" -o $outAar .
        if ($LASTEXITCODE -ne 0) { throw "Failed building libv2ray.aar" }
    } finally {
        Pop-Location
    }
    Write-Host "DONE libv2ray.aar"
}

if ($Engines -contains "arman") {
    Write-Host "=== Building Arman VPN Go core AAR ==="
    $ArmanCore = Join-Path $Src "arman-vpn-client\core"
    $goPath = (& go env GOPATH).Trim()
    $env:PATH = "$goPath\bin;$env:PATH"
    $env:CGO_LDFLAGS = "-Wl,-z,max-page-size=16384"
    Push-Location $ArmanCore
    try {
        $outAar = Join-Path $Root "engine\arman\libs\arman-core.aar"
        New-Item -ItemType Directory -Force -Path (Split-Path $outAar) | Out-Null
        & gomobile bind -v -target="android/arm64,android/arm,android/amd64" -androidapi 26 -trimpath `
            -ldflags="-s -w" -o $outAar ./mobile
        if ($LASTEXITCODE -ne 0) { throw "Failed building arman-core.aar" }
    } finally {
        Pop-Location
    }
    Write-Host "DONE arman-core.aar"
}

if ($Engines -contains "openvpn") {
    Write-Host "=== Staging OpenVPN 3 Core CMake dependencies ==="
    $CppTp = Join-Path $Root "engine\openvpn\src\main\cpp\third_party"
    New-Item -ItemType Directory -Force -Path $CppTp | Out-Null
    foreach ($dep in @("openvpn3", "mbedtls", "lz4", "asio")) {
        $target = Join-Path $CppTp $dep
        if (-not (Test-Path $target)) {
            cmd /c "mklink /J `"$target`" `"$(Join-Path $Src $dep)`""
        }
    }
    Write-Host "OpenVPN 3 sources linked for NDK CMake build."
}
