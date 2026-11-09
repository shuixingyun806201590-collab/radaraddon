#!/usr/bin/env bash
# Restricted signature verification only. No game or NeoForge startup.
set -euo pipefail
if [[ $# != 2 ]]; then
  echo "Usage: bash compile-identity.sh ARTIFACT_DIRECTORY OUTPUT_DIRECTORY" >&2
  exit 2
fi
artifact_dir=$(cd -- "$1" && pwd)
output_dir=$2
script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
java_bin=${JAVA_BIN:-java}
version=$("$java_bin" -m jdk.compiler/com.sun.tools.javac.Main -version)
[[ "$version" == 'javac 21.'* ]] || { echo "JDK 21 compiler module required: $version" >&2; exit 1; }
(
  cd -- "$artifact_dir"
  sha256sum -c - <<'HASHES'
1f186af8267c162ea5a707a7e50fb6d08f7704cbab5f88c0edcbd20a1d0be568  sable-common-1.21.1-2.0.6.jar
873633e35046e3761b277ff8a1ecad0d55d9a3014fa81a0b084c9aecba1f3bed  sable-companion-common-1.21.1-1.6.0.jar
HASHES
)
mkdir -p -- "$output_dir"
# Main-class invocation does not expand javac classpath wildcards; list both jars.
classpath="$artifact_dir/sable-common-1.21.1-2.0.6.jar:$artifact_dir/sable-companion-common-1.21.1-1.6.0.jar"
# This restricted probe targets the current Java 21 modules; it does not test --release/ct.sym support.
"$java_bin" -m jdk.compiler/com.sun.tools.javac.Main -source 21 -target 21 -cp "$classpath" -d "$output_dir" "$script_dir/IdentityApiProbe.java"
"$java_bin" -m jdk.jdeps/com.sun.tools.javap.Main -classpath "$output_dir" -c IdentityApiProbe
echo 'PASS: restricted identity signatures only; no NeoForge build or runtime verification.'
