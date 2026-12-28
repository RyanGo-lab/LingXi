# Run with PowerShell 7 on Windows, NDK r27d.
param([string]$Ndk=$env:ANDROID_NDK_HOME)
$ErrorActionPreference="Stop"
$tools="$Ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
$tempDir=Join-Path ([IO.Path]::GetTempPath()) ("lx-"+[guid]::NewGuid())
New-Item $tempDir -ItemType Directory|Out-Null
Push-Location $tempDir
try{
 tar -xf "$PSScriptRoot/chromaprint-1.5.1.tar.gz" --exclude=chromaprint-1.5.1/src/include "chromaprint-1.5.1/src"
 if($LASTEXITCODE){throw "source archive"}
 $src="chromaprint-1.5.1/src"
 $kiss="$src/3rdparty/kissfft"
 $flags=@("--target=aarch64-linux-android28","-O2","-fPIC","-DHAVE_ROUND=1","-DHAVE_LRINTF=1","-DUSE_KISSFFT=1","-I$src","-I$kiss")
 & "$tools/clang.exe" @flags -c "$src/avresample/resample2.c" "$kiss/kiss_fft.c" "$kiss/tools/kiss_fftr.c"
 if($LASTEXITCODE){throw "compile C"}
 $cpp="audio_processor chroma chroma_resampler chroma_filter spectrum fft fingerprinter image_builder simhash silence_remover fingerprint_calculator fingerprint_compressor fingerprint_decompressor fingerprinter_configuration fingerprint_matcher utils/base64 chromaprint fft_lib_kissfft".Split(" ")|ForEach-Object{"$src/$_.cpp"}
 $out="$PSScriptRoot/../src/main/jniLibs/arm64-v8a/liblxprint.so"
 & "$tools/clang++.exe" @flags -std=c++14 -include cstdint -static-libstdc++ -shared -s "-Wl,-z,max-page-size=16384" "-Wl,--no-undefined" $cpp "$PSScriptRoot/bridge.cpp" resample2.o kiss_fft.o kiss_fftr.o -o $out
 if($LASTEXITCODE){throw "compile C++"}
 Get-FileHash $out
}finally{Pop-Location}
