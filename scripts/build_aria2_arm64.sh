#!/usr/bin/env bash
set -euo pipefail

# Reproducible cross-compilation of aria2c for Android arm64-v8a (API 26+)
# Output: android/src/main/jniLibs/arm64-v8a/libaria2c.so

ARIA2_VERSION="1.37.0"
ARIA2_TARBALL="aria2-${ARIA2_VERSION}.tar.xz"
ARIA2_URL="https://github.com/aria2/aria2/releases/download/release-${ARIA2_VERSION}/${ARIA2_TARBALL}"
ARIA2_SHA256="60a420ad7085eb616cb6e2bdf0a7206d68ff3d37fb5a956dc44242eb2f79b66b"

ZLIB_VERSION="1.3.1"
ZLIB_TARBALL="zlib-${ZLIB_VERSION}.tar.gz"
ZLIB_URL="https://github.com/madler/zlib/releases/download/v${ZLIB_VERSION}/${ZLIB_TARBALL}"
ZLIB_SHA256="9a93b2b7dfdac77ceba5a558a580e74667dd6fede4585b91eefb60f03b72df23"

EXPAT_VERSION="2.6.4"
EXPAT_TAG="R_2_6_4"
EXPAT_TARBALL="expat-${EXPAT_VERSION}.tar.xz"
EXPAT_URL="https://github.com/libexpat/libexpat/releases/download/${EXPAT_TAG}/${EXPAT_TARBALL}"
EXPAT_SHA256="a69562d9dfc9ce02e9597683a1f165c9c183509268276e4d65510781f868a973"

OPENSSL_VERSION="3.3.2"
OPENSSL_TARBALL="openssl-${OPENSSL_VERSION}.tar.gz"
OPENSSL_URL="https://github.com/openssl/openssl/releases/download/openssl-${OPENSSL_VERSION}/${OPENSSL_TARBALL}"
OPENSSL_SHA256="2e8a40b01979afe8be0bbfb3de5dc1c6709fedb46d6c89c10da114ab5fc3d281"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
OUT_DIR="${REPO_ROOT}/android/src/main/jniLibs/arm64-v8a"
OUT_BIN="${OUT_DIR}/libaria2c.so"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME is not set" >&2
  exit 1
fi

HOST_TAG="linux-x86_64"
TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/${HOST_TAG}"
API=26
TARGET="aarch64-linux-android"

export PATH="${TOOLCHAIN}/bin:${PATH}"
export AR="${TOOLCHAIN}/bin/llvm-ar"
export CC="${TOOLCHAIN}/bin/${TARGET}${API}-clang"
export AS="${CC}"
export CXX="${TOOLCHAIN}/bin/${TARGET}${API}-clang++"
export LD="${TOOLCHAIN}/bin/ld.lld"
export RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
export STRIP="${TOOLCHAIN}/bin/llvm-strip"

WORK_DIR="${RUNNER_TEMP:-/tmp}/aria2-arm64-build"
PREFIX="${WORK_DIR}/prefix"
mkdir -p "${WORK_DIR}/src" "${PREFIX}" "${OUT_DIR}"

download_and_verify() {
  local url="$1"
  local file="$2"
  local sha="$3"
  local dest="${WORK_DIR}/src/${file}"
  if [[ ! -f "${dest}" ]]; then
    curl -fsSL -o "${dest}" "${url}"
  fi
  if [[ -n "${sha}" ]]; then
    echo "${sha}  ${dest}" | sha256sum -c -
  else
    test -s "${dest}"
  fi
}

NPROC="$(nproc 2>/dev/null || echo 4)"

echo "==> [1/4] Building zlib ${ZLIB_VERSION} for arm64-v8a"
download_and_verify "${ZLIB_URL}" "${ZLIB_TARBALL}" "${ZLIB_SHA256}"
tar -xf "${WORK_DIR}/src/${ZLIB_TARBALL}" -C "${WORK_DIR}/src"
pushd "${WORK_DIR}/src/zlib-${ZLIB_VERSION}" >/dev/null
./configure --prefix="${PREFIX}" --static
make -j"${NPROC}"
make install
popd >/dev/null

echo "==> [2/4] Building expat ${EXPAT_VERSION} for arm64-v8a"
download_and_verify "${EXPAT_URL}" "${EXPAT_TARBALL}" ""
tar -xf "${WORK_DIR}/src/${EXPAT_TARBALL}" -C "${WORK_DIR}/src"
pushd "${WORK_DIR}/src/expat-${EXPAT_VERSION}" >/dev/null
./configure \
  --host="${TARGET}" \
  --prefix="${PREFIX}" \
  --enable-static \
  --disable-shared \
  --without-examples \
  --without-tests \
  --without-docbook
make -j"${NPROC}"
make install
popd >/dev/null

echo "==> [3/4] Building OpenSSL ${OPENSSL_VERSION} for arm64-v8a"
download_and_verify "${OPENSSL_URL}" "${OPENSSL_TARBALL}" ""
tar -xf "${WORK_DIR}/src/${OPENSSL_TARBALL}" -C "${WORK_DIR}/src"
pushd "${WORK_DIR}/src/openssl-${OPENSSL_VERSION}" >/dev/null
ANDROID_NDK_ROOT="${ANDROID_NDK_HOME}" ./Configure android-arm64 \
  -D__ANDROID_API__="${API}" \
  --prefix="${PREFIX}" \
  no-shared \
  no-tests \
  no-ui-console
make -j"${NPROC}" build_libs
make install_sw
popd >/dev/null

echo "==> [4/4] Building aria2 ${ARIA2_VERSION} for arm64-v8a"
download_and_verify "${ARIA2_URL}" "${ARIA2_TARBALL}" "${ARIA2_SHA256}"
tar -xf "${WORK_DIR}/src/${ARIA2_TARBALL}" -C "${WORK_DIR}/src"
pushd "${WORK_DIR}/src/aria2-${ARIA2_VERSION}" >/dev/null
PKG_CONFIG_LIBDIR="${PREFIX}/lib/pkgconfig" \
CPPFLAGS="-I${PREFIX}/include" \
LDFLAGS="-L${PREFIX}/lib -static-libstdc++" \
./configure \
  --host="${TARGET}" \
  --prefix="${PREFIX}" \
  --enable-static \
  --disable-shared \
  --disable-nls \
  --without-gnutls \
  --with-openssl \
  --with-libz \
  --with-libexpat \
  --without-libxml2 \
  --without-sqlite3 \
  --without-libssh2 \
  --without-libcares \
  --enable-bittorrent \
  --enable-metalink \
  --enable-websocket \
  ARIA2_STATIC=yes
make -j"${NPROC}" -C src aria2c
"${STRIP}" src/aria2c
cp src/aria2c "${OUT_BIN}"
chmod 755 "${OUT_BIN}"
popd >/dev/null

echo "==> Verifying ${OUT_BIN}"
ls -lh "${OUT_BIN}"
file "${OUT_BIN}"
readelf -h "${OUT_BIN}" | grep -E "Class:|Machine:"
if ! file "${OUT_BIN}" | grep -qi "aarch64"; then
  echo "ERROR: ${OUT_BIN} is not an aarch64 ELF binary!" >&2
  exit 1
fi
echo "==> Successfully built ${OUT_BIN}"
