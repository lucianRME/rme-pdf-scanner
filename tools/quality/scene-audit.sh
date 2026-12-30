#!/usr/bin/env bash
# Host JDK 17. Reuse Kotlin 2.2.20 already cached by the offline Android build.
set -eu
dest=${1:?Supply a new output directory}
seed=${2:-829101}
umask 077
mkdir "$dest"
root=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
cp=$(find "$root/org.jetbrains.kotlin" "$root/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm" "$root/org.jetbrains/annotations" -name '*.jar' |
    grep -E '/2.2.20/|/kotlin-reflect/2.2.10/|coroutines-core-jvm/.*/.*\.jar|/annotations/' |
    grep -vE "gradle-plugin|compiler-runner|scripting|analysis|build-tools|compose-compiler" | sort | paste -sd: -)
main=app/src/main/java/org/synapseworks/pageharbor
sources=("$main/document/crop/ImportCropGeometry.kt" tools/quality/SceneAudit.kt)
for file in "$main"/image/*.kt; do
    if [[ "$file" != */DisplayBitmapDecoder.kt ]]; then sources+=("$file"); fi
done
git rev-parse HEAD > "$dest/revision"
echo "$seed" > "$dest/seed"
shasum -a 256 "${sources[@]}" > "$dest/sources.sha256"
java -Xmx600m -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp "$cp" "${sources[@]}" -d "$dest/scene.jar"
java -Djava.awt.headless=true -Xmx400m -cp "$dest/scene.jar:$cp" org.synapseworks.pageharbor.document.crop.SceneAuditKt \
    "$dest/images.csv" "$seed" > "$dest/crop.csv"
