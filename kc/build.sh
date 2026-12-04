#!/usr/bin/env bash
# build.sh builds detekt on kc: detekt-cli from the sources of this
# checkout of detekt (its main and kc's changes to it), compiled with
# kotlinc against kc's Analysis API (jvm/kc-aa in kotlin-compiler-go) and
# the Analysis API jar kc's jvm/aa-api builds, of the Kotlin version that kc
# is on (VERSION in its jvm/ksp/build.sh, 2.4.21 at the default
# KC_VERSION, 2.5.0-RC2 on kc's main). kc answers the Analysis API session detekt's rules analyze
# in (kc/detekt.md).
#
#	kc/build.sh [test]
#
# kc is the kotlin-compiler-go checkout in $KC_SRC, as it is, or else
# $KC_REPO at $KC_VERSION, checked out shallow into build/kc and made again
# when it is at another commit. KC_VERSION is a kc release, the tag it is
# published under, the version gradle/libs.versions.toml's kc names (such
# as 2.4.21-3), or a commit; the environment's KC_VERSION overrides the
# one pinned here:
#
#	KC_VERSION=2.4.21-3 kc/build.sh test
#
# kc's jvm/kc-aa/build.sh builds kc-aa.jar and libkc.so there, which needs
# Go.
#
# detekt's sources are those of $DETEKT_SRC, another checkout of detekt,
# such as a worktree of its main, if set, else those of this checkout:
#
#	git worktree add ../detekt-main main
#	DETEKT_SRC=../detekt-main kc/build.sh test
#
# The fixtures and their findings are this checkout's kc/ in any case.
#
# It writes, into $KC_DETEKT_OUT (default kc/build), detekt.jar and
# classpath.txt, the class path run.sh runs it with.
#
# "test" then runs detekt with --all-rules and type resolution over
# test/src and compares its findings, one "file:line:column rule" per line,
# with test/want.txt, what stock detekt-cli, built from detekt's main,
# finds there. It does the same over the multiplatform fixture mpp, as one
# module against mpp/want-plain.txt, what plain stock finds, and with
# -Ddetekt.fragments against mpp/want-mpp.txt, what stock with a module per
# fragment finds (bench/stock-mpp). bench/stock-want.sh writes the want
# files; test/known-want.txt and mpp/known-*.txt list kc's known
# differences, each with its reason.
#
# Only what detekt-cli runs is built: detekt-api, -core, -parser,
# -psi-utils, -metrics, -suppressors, -tooling, -utils, the rule sets of
# detekt-rules, the reports and the command line. detekt's Gradle build adds two things,
# which build.sh does too: the Poko compiler plugin for detekt-api, and its
# BuildConfig.
set -euo pipefail

KC_REPO=https://github.com/barteo/kotlin-compiler-go.git
# The kc release gradle/libs.versions.toml takes from Maven Central.
KC_VERSION=${KC_VERSION:-2.4.21-3}
MAVEN=${MAVEN_REPO:-https://repo1.maven.org/maven2}

here=$(cd "$(dirname "$0")" && pwd)
src=$(cd "${DETEKT_SRC:-$here/..}" && pwd)
out=${KC_DETEKT_OUT:-$here/build}
mkdir -p "$out/m2"
out=$(cd "$out" && pwd)
export JAVA_TOOL_OPTIONS=${KC_JAVA_TOOL_OPTIONS:-}
java_home=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}
mode=${1:-}

# kc: $KC_SRC, or $KC_VERSION, a tag or a commit, shallow. A checkout
# that has KC_VERSION, as a tag or a commit, at its HEAD is kept, as the
# workflow's is.
if [ -n "${KC_SRC:-}" ]; then
	kc=$(cd "$KC_SRC" && pwd)
else
	kc=$out/kc
	want=$(git -C "$kc" rev-parse -q --verify "$KC_VERSION^{commit}" 2>/dev/null || true)
	if [ -z "$want" ] || [ "$(git -C "$kc" rev-parse -q --verify HEAD 2>/dev/null)" != "$want" ]; then
		rm -rf "$kc"
		git init -q "$kc"
		git -C "$kc" remote add origin "$KC_REPO"
		if [[ $KC_VERSION =~ ^[0-9a-f]{40}$ ]]; then
			git -C "$kc" fetch -q --depth 1 origin "$KC_VERSION"
		else
			git -C "$kc" fetch -q --depth 1 origin "+refs/tags/$KC_VERSION:refs/tags/$KC_VERSION" ||
				{ echo "build.sh: kc has no release $KC_VERSION (a tag of $KC_REPO), nor is it a full commit hash" >&2; exit 1; }
		fi
		git -C "$kc" checkout -q --detach "$KC_VERSION^{commit}"
	fi
fi
# The Kotlin version kc is on: that of its Analysis API and kotlin-compiler.
kv=$(sed -n 's/^VERSION=//p' "$kc/jvm/ksp/build.sh")
[ -n "$kv" ] || { echo "build.sh: no VERSION in $kc/jvm/ksp/build.sh" >&2; exit 1; }

# kc's Analysis API: kc-aa.jar and libkc.so, built again if their sources
# are newer.
kcaa=$kc/jvm/kc-aa
if [ ! -s "$kcaa/build/kc-aa.jar" ] || [ ! -s "$kcaa/build/libkc.so" ] ||
	[ -n "$(find "$kcaa/src" "$kcaa/gen" "$kcaa/build.sh" "$kc/jvm/libkc/src" "$kc/jvm/aa-api/build.sh" "$kc/jvm/ksp/build.sh" \
		"$kc/psi/kinds.txt" -newer "$kcaa/build/kc-aa.jar" -print -quit)" ] ||
	[ -n "$(find "$kc" -name '*.go' -not -path '*/build/*' -newer "$kcaa/build/libkc.so" -print -quit)" ]; then
	"$kcaa/build.sh" >/dev/null
fi
lib=$kc/jvm/ksp/build/aa/m2
aa=$kc/jvm/ksp/build/aa/kc-aa-api-$kv.jar
kotlin=$lib/kotlin-compiler-$kv.jar:$lib/kotlin-stdlib-$kv.jar:$lib/kotlin-reflect-$kv.jar
runtime=$kotlin:$lib/kotlinx-coroutines-core-jvm-1.8.0.jar:$lib/annotations-23.0.0.jar:$lib/caffeine-2.9.3.jar
kotlinc() { java -Xmx3g -cp "$kotlin:$lib/kotlinx-coroutines-core-jvm-1.8.0.jar:$lib/annotations-23.0.0.jar" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect "$@"; }

# fetch PATH downloads PATH from Maven Central into build/m2, retrying on
# the 429s it sends to busy clients.
fetch() {
	local path=$1 dst=$out/m2/$(basename "$1")
	[ -s "$dst" ] && return
	for i in 1 2 3 4 5 6 7 8; do
		curl -sSfL -o "$dst.tmp" "$MAVEN/$path" && mv "$dst.tmp" "$dst" && return
		sleep $((i * 3))
	done
	echo "build.sh: can't download $MAVEN/$path" >&2
	exit 1
}
# jars GROUP:ARTIFACT:VERSION... fetches those jars and prints their class
# path, ":"-prefixed. The versions are those of detekt's
# gradle/libs.versions.toml.
jars() {
	local c g a v cp=
	for c; do
		IFS=: read -r g a v <<< "$c"
		fetch "${g//.//}/$a/$v/$a-$v.jar"
		cp=$cp:$out/m2/$a-$v.jar
	done
	echo "$cp"
}
deps=$(jars com.github.ajalt.clikt:clikt-core-jvm:5.1.0 org.snakeyaml:snakeyaml-engine:3.2 \
	org.jetbrains.kotlinx:kotlinx-html-jvm:0.12.0 io.github.detekt.sarif4k:sarif4k-jvm:0.8.0 \
	org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.13.0 org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.13.0 \
	org.jetbrains.kotlinx:kotlinx-serialization-json-io-jvm:1.13.0 org.jetbrains.kotlinx:kotlinx-io-core-jvm:0.8.2 \
	org.jetbrains.kotlinx:kotlinx-io-bytestring-jvm:0.8.2)
poko=$(jars dev.drewhamilton.poko:poko-compiler-plugin:0.23.1 dev.drewhamilton.poko:poko-annotations-jvm:0.23.1)
pokoPlugin=$out/m2/poko-compiler-plugin-0.23.1.jar
pokoAnnotations=$out/m2/poko-annotations-jvm-0.23.1.jar

# detekt's modules, in dependency order. detekt-report-complexity is only
# on the class path the HTML and Markdown reports compile against, as in
# detekt's Gradle build: it isn't in the jar. detekt-core analyzes through
# the AnalysisEngine of detekt-kotlin-analysis-engine, which
# detekt-kotlin-analysis-engine-kc implements on kc-aa, the engine its
# service file names (detekt-kotlin-analysis-api has no sources: it only
# brings the Analysis API).
modules=(
	detekt-utils detekt-parser detekt-psi-utils detekt-api detekt-tooling detekt-metrics detekt-suppressors
	detekt-kotlin-analysis-engine detekt-kotlin-analysis-engine-kc detekt-core
	detekt-rules-complexity detekt-rules-coroutines detekt-rules-comments detekt-rules-empty-blocks
	detekt-rules-potential-bugs detekt-rules-exceptions detekt-rules-naming detekt-rules-performance
	detekt-rules-standard-library detekt-rules-style
	detekt-report-complexity detekt-report-html detekt-report-markdown detekt-report-sarif detekt-report-checkstyle
	detekt-cli
)
compileOnly=" detekt-report-complexity "
classes=$out/classes
rm -rf "$classes" "$out/gen"
mkdir -p "$classes"
cp="$aa:$runtime:$kcaa/build/kc-aa.jar$deps"
for m in "${modules[@]}"; do
	extra=()
	srcs=$(find "$src/$m/src/main/kotlin" -name '*.kt' | sort)
	if [ "$m" = detekt-api ]; then
		# The BuildConfig detekt's Gradle build generates, and Poko, which
		# writes the equals, hashCode and toString of its @Poko classes.
		version=$(sed -n 's/.*const val DETEKT: String = "\(.*\)"/\1/p' "$src/build-logic/src/main/kotlin/Versions.kt")
		mkdir -p "$out/gen/$m"
		cat > "$out/gen/$m/BuildConfig.kt" <<-EOF
		// Generated by kc/build.sh, as detekt's Gradle build generates it.
		package dev.detekt.detekt_api

		internal object BuildConfig {
		    const val DETEKT_VERSION: String = "$version"
		    const val KOTLIN_IMPLEMENTATION_VERSION: String = "$kv"
		}
		EOF
		srcs="$srcs $out/gen/$m/BuildConfig.kt"
		extra=(-Xplugin="$pokoPlugin" -P plugin:poko-compiler-plugin:enabled=true
			-P plugin:poko-compiler-plugin:pokoAnnotation=dev/drewhamilton/poko/Poko)
		cp=$cp:$pokoAnnotations
	fi
	echo "build.sh: $m" >&2
	# kotlin-compiler puts the message collector key and the K1 API that
	# the psi utilities still use behind opt-ins, and 2.5.0-RC2 marks
	# experimental some of the PSI (KtResolvable) too. detekt's Gradle
	# build passes the same opt-ins.
	kotlinc -cp "$cp" -d "$classes/$m" -module-name "$m" -jvm-target 17 -jvm-default=no-compatibility -nowarn \
		-opt-in=org.jetbrains.kotlin.config.MessageCollectorAccess -opt-in=org.jetbrains.kotlin.K1Deprecation \
		-opt-in=org.jetbrains.kotlin.psi.KtExperimentalApi \
		"${extra[@]}" $srcs 2>&1 | grep -v '^warning' >&2 || true
	[ -d "$classes/$m" ] && [ -n "$(find "$classes/$m" -name '*.class' -print -quit)" ] ||
		{ echo "build.sh: $m doesn't compile" >&2; exit 1; }
	[ -d "$src/$m/src/main/resources" ] && cp -R "$src/$m/src/main/resources/." "$classes/$m/"
	cp=$cp:$classes/$m
done

# One jar of the modules, their service files joined.
jarRoot=$out/jar
rm -rf "$jarRoot"
mkdir -p "$jarRoot"
for m in "${modules[@]}"; do
	[[ $compileOnly == *" $m "* ]] && continue
	cp -R "$classes/$m/." "$jarRoot/"
done
rm -rf "$jarRoot/META-INF/services"
mkdir -p "$jarRoot/META-INF/services"
for m in "${modules[@]}"; do
	[[ $compileOnly == *" $m "* ]] && continue
	if [ -d "$classes/$m/META-INF/services" ]; then
		for f in "$classes/$m"/META-INF/services/*; do
			cat "$f" >> "$jarRoot/META-INF/services/$(basename "$f")"
			echo >> "$jarRoot/META-INF/services/$(basename "$f")"
		done
	fi
done
rm -f "$out/detekt.jar"
(cd "$jarRoot" && jar cf "$out/detekt.jar" .)
echo "$out/detekt.jar:$kcaa/build/kc-aa.jar:$aa:$runtime$deps$poko" | sed "s|:$pokoPlugin||" > "$out/classpath.txt"
echo "$out/detekt.jar"

[ "$mode" = test ] || exit 0

# fixture NAME ROOT WANT INPUTS [FRAGMENTS] runs detekt over INPUTS, the
# directories under ROOT, with the stdlib and the JDK, and the fragments
# -Ddetekt.fragments names, and compares its findings, their paths
# relative to ROOT, with WANT: what stock detekt-cli finds there, with the
# known differences WANT's known-*.txt lists, the stock findings kc lacks
# ("- finding") and those it has more ("+ finding"). The want files are
# stock's alone (bench/stock-want.sh): kc's findings never rewrite them.
fixture() {
	local name=$1 root=$2 want=$3 inputs=$4 fragments=${5:-} dir=$out/test/$1 known
	mkdir -p "$dir"
	KC_JAVA_OPTS="${fragments:+-Ddetekt.fragments=$fragments }${KC_JAVA_OPTS:-}" KC_DETEKT_OUT=$out \
		"$here/run.sh" -i "$inputs" --analysis-mode full --all-rules -cp "$lib/kotlin-stdlib-$kv.jar" \
		--jdk-home "$java_home" -r checkstyle:"$dir/findings.xml" > "$dir/run.txt" 2>&1 || true
	[ -s "$dir/findings.xml" ] || { cat "$dir/run.txt" >&2; echo "build.sh: detekt wrote no report on $name" >&2; exit 1; }
	# detekt reports paths relative to the working directory.
	python3 -I - "$dir/findings.xml" "$root" > "$dir/findings.txt" <<-'EOF'
	import os, sys, xml.etree.ElementTree as ET
	root = os.path.realpath(sys.argv[2])
	out = []
	for f in ET.parse(sys.argv[1]).getroot().iter("file"):
	    name = os.path.relpath(os.path.realpath(f.get("name")), root)
	    for e in f.iter("error"):
	        out.append(f"{name}:{e.get('line')}:{e.get('column')} {e.get('source').split('.')[-1]}")
	print("\n".join(sorted(out)))
	EOF
	if grep -q '^kc: ' "$dir/run.txt"; then
		grep '^kc: ' "$dir/run.txt" >&2
	fi
	known=$(dirname "$want")/known-$(basename "$want" .txt | sed 's/^want-//').txt
	if [ -f "$known" ]; then
		{ sed -n 's/^- //p' "$known" | sort | comm -23 <(sort "$want") -; sed -n 's/^+ //p' "$known"; } | sort > "$dir/want.txt"
	else
		sort "$want" > "$dir/want.txt"
	fi
	if diff -u "$dir/want.txt" "$dir/findings.txt"; then
		echo "detekt: $name ok ($(wc -l < "$dir/findings.txt") findings)"
	else
		failed="$failed $name"
	fi
}

rm -rf "$out/test"
failed=
fixture src "$here/test/src" "$here/test/want.txt" "$here/test/src"
# kc/mpp, as one module, as plain detekt-cli analyzes it, and as a module
# per fragment.
fixture mpp-plain "$here/mpp" "$here/mpp/want-plain.txt" "$here/mpp/common:$here/mpp/jvm"
fixture mpp "$here/mpp" "$here/mpp/want-mpp.txt" "$here/mpp/common:$here/mpp/jvm" \
	"common=$here/mpp/common;jvm=$here/mpp/jvm:common"
[ -z "$failed" ] || { echo "build.sh: detekt's findings differ on$failed" >&2; exit 1; }
