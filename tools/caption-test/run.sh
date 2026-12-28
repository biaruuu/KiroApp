#!/usr/bin/env bash
# Caption converter check. Needs g++, a JDK (for jni.h) and Go. Pass -update to rewrite expected/.
set -euo pipefail
cd "$(dirname "$0")"
jdk="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
g++ -std=c++17 -Wall -I"$jdk/include" -I"$jdk/include/linux" normalize_main.cpp -o "$out/normalize"
go run check.go -converter "$out/normalize" "$@"
