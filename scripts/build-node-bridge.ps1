# build-node-bridge.ps1
# 用于交叉编译 Android arm64-v8a 与 x86_64 的 libnode-bridge.so

param(
    [string]$NdkPath = "C:\Users\Administrator\AppData\Local\Android\Sdk\ndk\28.0.13004108"
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $PSScriptRoot
$ndkBin = Join-Path $NdkPath "toolchains\llvm\prebuilt\windows-x86_64\bin"

if (-not (Test-Path $ndkBin)) {
    Write-Error "NDK toolchain bin directory not found at: $ndkBin"
    exit 1
}

$includeDir = "$projectRoot/app/src/main/cpp/node/include/node"
$srcDir = "$projectRoot/app/src/main/cpp/node"

$abis = @("arm64-v8a", "x86_64")
foreach ($abi in $abis) {
    Write-Host "Building libnode-bridge.so for $abi..." -ForegroundColor Cyan
    $compilerName = if ($abi -eq "arm64-v8a") { "aarch64-linux-android24-clang++.cmd" } else { "x86_64-linux-android24-clang++.cmd" }
    $compiler = Join-Path $ndkBin $compilerName
    
    $libNodeSo = "$projectRoot/app/src/main/jniLibs/$abi/libnode.so"
    $outputSo = "$projectRoot/app/src/main/jniLibs/$abi/libnode-bridge.so"
    
    $cmd = "`"$compiler`" -shared -fPIC -std=c++17 -static-libstdc++ -I `"$includeDir`" -I `"$srcDir`" `"$srcDir/node-runner.cpp`" `"$srcDir/node-bridge.cpp`" `"$libNodeSo`" -llog -o `"$outputSo`""
    cmd.exe /c $cmd
    
    if (-not (Test-Path $outputSo)) {
        Write-Error "Failed to build libnode-bridge.so for $abi"
        exit 1
    }
    
    $fileInfo = Get-Item $outputSo
    Write-Host "Successfully compiled $abi libnode-bridge.so ($($fileInfo.Length) bytes)" -ForegroundColor Green
}
