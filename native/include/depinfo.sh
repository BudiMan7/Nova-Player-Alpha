#!/bin/bash -e

## Dependency versions
# Make sure to keep v_ndk and v_ndk_n in sync, both are listed on the NDK download page

v_sdk=11076708_latest
v_ndk=r30
v_ndk_n=30.0.16248370
v_sdk_platform=37
v_sdk_build_tools=36.0.0

v_lua=5.2.4
v_unibreak=8.0.1
v_harfbuzz=15.2.0
v_fribidi=1.0.18
v_freetype=2.15.0
v_mbedtls=3.6.8
v_libxml2=2.15.4
v_fontconfig=2.18.4
v_curl=8.23.0


## Dependency tree

dep_mbedtls=()
dep_dav1d=()
dep_libxml2=()
dep_ffmpeg=(mbedtls dav1d libxml2)
dep_freetype2=()
dep_fontconfig=(libxml2 freetype2)
dep_fribidi=()
dep_harfbuzz=()
dep_unibreak=()
dep_libass=(freetype2 fontconfig fribidi harfbuzz unibreak)
dep_lua=()
dep_libplacebo=()
dep_curl=(mbedtls)
dep_mpv=(ffmpeg libass lua libplacebo curl)
dep_mpv_android=(mpv)


## Pinned git dependencies (NOVA Player)
# Each entry is "<tag>" plus the commit that tag must resolve to.
# download-deps.sh aborts if a tag ever points somewhere else (tag moved or retagged).
# Upstream mpv-android leaves mpv, dav1d, libass and libplacebo unpinned (git HEAD);
# NOVA pins them so a build can be reproduced.
v_mpv=v0.42.0;          c_mpv=b0841e8c4d156b8403dc1876c4cbd9011eb583f3
v_ffmpeg=n9.0.3;        c_ffmpeg=76c070aa057b590b75343e848f8b98b03c496572
v_dav1d=1.5.5;          c_dav1d=6c7bee685677fd997a431302be4fea8ea4017606
v_libass=0.17.5;        c_libass=4a05d8127f525943ebf45fdc6497c9e665947f0d
v_libplacebo=v7.387.0;  c_libplacebo=275f7dea27924cdd34ab2e6c20e448b6bc4fab65
