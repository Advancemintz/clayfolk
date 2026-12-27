#!/bin/sh
# Builds the Rust core for every platform into mod/natives.
# Needs: rustup targets below, cargo-zigbuild and zig (pip install ziglang).
set -e
cd "$(dirname "$0")"
build() { # rust target, folder in the jar, file name
	cargo zigbuild --release -p clay-ffi --lib --target "$1"
	mkdir -p "mod/natives/$2"
	cp "target/${1%.2.*}/release/$3" "mod/natives/$2/$3"
}
# Oldest macOS to support. Without this, zig targets its own default (15.0 when last checked).
export MACOSX_DEPLOYMENT_TARGET=11.0
build x86_64-unknown-linux-gnu.2.28 linux-x86_64 libclay_ffi.so
build aarch64-unknown-linux-gnu.2.28 linux-aarch64 libclay_ffi.so
build x86_64-pc-windows-gnu windows-x86_64 clay_ffi.dll
build x86_64-apple-darwin macos-x86_64 libclay_ffi.dylib
build aarch64-apple-darwin macos-aarch64 libclay_ffi.dylib
