#!/usr/bin/env bash
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.
#
# Packages Minosoft for every platform on the machine it runs on, and checks
# that each package holds the native libraries of its own platform and no other.
# The package for this machine is also started, as far as printing its help.
set -euo pipefail
cd "$(dirname "$0")/.."

case "$(uname -s)-$(uname -m)" in
  Linux-x86_64) own=linux-amd64 ;;
  Linux-aarch64) own=linux-aarch64 ;;
  Darwin-x86_64) own=mac-amd64 ;;
  Darwin-arm64) own=mac-aarch64 ;;
  *) own= ;;
esac

java=java
if [[ -n "${JAVA_HOME:-}" ]]; then
  java="${JAVA_HOME}/bin/java"
fi

failed=0

# expect <jar listing> <package> <path that must be in it>
expect() {
  if ! grep -q "$3" <<<"$1"; then
    echo "$2 has no $3" >&2
    failed=1
  fi
}

for os in linux windows mac; do
  for architecture in amd64 aarch64; do
    ./gradlew --console=plain -q fatJar \
      "-Pplatform=${os}" "-Parchitecture=${architecture}" "-Pminosoft.updates=true"

    package="${os}-${architecture}"
    # shellcheck disable=SC2012 # Our own file names. The newest, in case an earlier version's package is still there.
    jar="$(ls -t build/libs/minosoft-fat-"${package}"-*.jar | head -n 1)"
    listing="$(unzip -Z1 "${jar}")"

    case "${os}" in
      linux) jna=linux lwjgl=linux zstd=linux ;;
      windows) jna=win32 lwjgl=windows zstd=win ;;
      mac) jna=darwin lwjgl=macos zstd=darwin ;;
    esac
    case "${architecture}" in
      amd64) jna_arch=x86-64 lwjgl_arch=x64 zstd_arch='\(amd64\|x86_64\)' ;;
      aarch64) jna_arch=aarch64 lwjgl_arch=arm64 zstd_arch=aarch64 ;;
    esac
    expect "${listing}" "${package}" "^com/sun/jna/${jna}-${jna_arch}/.*jnidispatch"
    expect "${listing}" "${package}" "^${lwjgl}/${lwjgl_arch}/org/lwjgl/.*lwjgl\."
    expect "${listing}" "${package}" "^${zstd}/${zstd_arch}/libzstd"

    foreign="$(grep 'jnidispatch' <<<"${listing}" | grep -v "^com/sun/jna/${jna}-${jna_arch}/" || true)"
    if [[ -n "${foreign}" ]]; then
      printf '%s has the libraries of another platform:\n%s\n' "${package}" "${foreign}" >&2
      failed=1
    fi
    if [[ "${package}" == "${own}" ]] && ! output="$("${java}" -jar "${jar}" --help 2>&1)"; then
      printf '%s does not start:\n%s\n' "${package}" "${output}" >&2
      failed=1
    fi
    echo "${jar}"
  done
done

exit "${failed}"
