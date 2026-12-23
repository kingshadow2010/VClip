#!/usr/bin/env bash
# Run from a clean checkout in MSYS2 UCRT64. See .github/workflows/media.yml.
set -euo pipefail
mkdir -p out/bin work prefix sources
root=$PWD
prefix=$(cygpath -m "$root/prefix")
export PKG_CONFIG_LIBDIR="$prefix/lib/pkgconfig"
export CFLAGS="-O2"
export LDFLAGS="-static"
fetch() {
  if [[ -n "${VCLIP_SOURCES:-}" ]]; then
    cp "$VCLIP_SOURCES/$1.tar.gz" "sources/$1.tar.gz"
  else
    curl -fsSL --retry 4 "https://codeload.github.com/$2/tar.gz/$3" -o "sources/$1.tar.gz"
  fi
  mkdir -p "work/$1"
  tar xzf "sources/$1.tar.gz" -C "work/$1" --strip-components=1
}
fetch ffmpeg FFmpeg/FFmpeg 74e4393595cf2b5857f0da925c4e0dd74ea306e5
fetch x264 mirror/x264 c24e06c2e184345ceb33eb20a15d1024d9fd3497
fetch nv FFmpeg/nv-codec-headers f2053071ea93137255b6dcf42e9b4c9e0965a44e
fetch amf GPUOpen-LibrariesAndSDKs/AMF 57ee0cfb0e1a08d9041f77435653794c1b012be0
fetch vpl intel/libvpl ec718e8ede859f16d29c3cdeba3a3025031bc83d
fetch zlib madler/zlib da607da739fa6047df13e66a2af6b8bec7c2a498
# Only AMF's public headers are used. Exclude the SDK samples and binary payloads.
tar czf sources/amf.tar.gz -C work amf/amf/public/include amf/LICENSE.txt
cp native/build.sh .github/workflows/media.yml sources/
pacman -Q >sources/toolchain.txt
tar cf out/media-source.tar sources
mkdir -p prefix/include
cp -r work/amf/amf/public/include prefix/include/AMF
cp -r work/nv/include/ffnvcodec prefix/include/
sed "s|@@PREFIX@@|$prefix|g" work/nv/ffnvcodec.pc.in > work/ffnvcodec.pc
for lib in vpl zlib; do
  cmake -G Ninja -S work/$lib -B work/$lib-build -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$prefix" -DCMAKE_INSTALL_LIBDIR=lib -DBUILD_SHARED_LIBS=OFF -DINSTALL_EXAMPLES=OFF -DZLIB_BUILD_SHARED=OFF -DZLIB_BUILD_TESTING=OFF
  cmake --build work/$lib-build -j4
  cmake --install work/$lib-build
done
mkdir -p prefix/lib/pkgconfig
cp work/ffnvcodec.pc prefix/lib/pkgconfig/
(cd work/x264 && ./configure --prefix="$prefix" --enable-static --disable-cli --disable-opencl && make -j4 && make install)
cd work/ffmpeg
./configure --disable-autodetect --disable-network --disable-debug --disable-doc --disable-ffplay --disable-everything \
  --enable-gpl --enable-version3 --enable-static --disable-shared --enable-w32threads \
  --extra-cflags="-I$prefix/include" --extra-ldflags="-L$prefix/lib -static" --extra-libs="-lstdc++ -lole32 -luuid -ladvapi32 -lcfgmgr32" --pkg-config-flags=--static \
  --enable-zlib --enable-libx264 --enable-libvpl --enable-amf --enable-ffnvcodec --enable-nvenc --enable-d3d11va \
  --enable-protocol=file,pipe --enable-indev=lavfi --enable-demuxer=mov,h264,rawvideo,pcm_s16le \
  --enable-muxer=h264,mp4,null,rawvideo,image2 --enable-parser=h264,aac \
  --enable-encoder=rawvideo,wrapped_avframe,libx264,h264_qsv,h264_amf,h264_nvenc,aac,pcm_s16le,png \
  --enable-decoder=wrapped_avframe,h264,rawvideo,aac,pcm_s16le --enable-bsf=h264_metadata,setts,h264_mp4toannexb \
  --enable-filter=color,scale,pad,format,fps,null,anull,aresample,aformat,trim,atrim,gfxcapture,hwdownload,buffer,buffersink,abuffer,abuffersink
grep -E "CONFIG_(GFXCAPTURE_FILTER|H264_MUXER|PCM_S16LE_DEMUXER|H264_QSV_ENCODER)" config_components.h
make -j4
cp ffmpeg.exe ffprobe.exe COPYING.GPLv3 "$root/out/bin/"
./ffmpeg.exe -hide_banner -encoders | grep h264
./ffmpeg.exe -hide_banner -filters | grep gfxcapture
objdump -p ffmpeg.exe | grep 'DLL Name'
./ffmpeg.exe -v error -f lavfi -i color=s=640x360:r=30 -frames:v 30 -c:v libx264 -bsf:v h264_metadata=aud=insert -f h264 sample.h264
./ffmpeg.exe -v error -framerate 30 -f h264 -i sample.h264 -c:v copy -bsf:v setts=pts=N*40000:dts=N*40000:duration=40000 sample.mp4
./ffprobe.exe -v error -show_streams sample.mp4
