#!/usr/bin/env bash
# vs-stock.sh times stock detekt-cli with --parallel against detekt on kc
# (kc/run.sh, which adds --parallel and a class-data sharing archive, on
# what kc/build.sh built into $KC_DETEKT_OUT), round robin, and prints each
# one's median and minimum wall time, its median peak memory (the JVM
# process's maximum resident set, which for kc includes the Go runtime's
# heap in it), the speedup of the medians and whether kc's findings were
# the same in every run. It writes the findings of each one's first run,
# one "file:line:column rule" per line, into out-dir's stock.txt and
# kc.txt, and those only one of them has into only-stock.txt and
# only-kc.txt.
#
#	STOCK_JAR=detekt-cli-<version>-all.jar RUNS=5 kc/bench/vs-stock.sh out-dir -- detekt arguments
#
# Stock is detekt-cli built from detekt's main (./gradlew
# :detekt-cli:shadowJar) at the commit the detekt on kc is on, so that the
# differences in findings are kc's, not changes in detekt.
#
# The arguments are detekt-cli's, the same for both (--analysis-mode full
# --all-rules -cp ... --jdk-home ...); compiler options such as -opt-in go
# last. A first run of each, which writes kc's archive and warms the page
# cache, is discarded. KC_JAVA_OPTS adds JVM options to kc's runs.
#
# STOCK_FRAGMENTS=common=DIR;jvm=DIR:common runs stock with a source module
# per fragment, each depending on the fragments it refines, as Gradle's
# multiplatform compilations do (kc/bench/stock-mpp). Plain detekt-cli
# puts all the roots in one module, where an expect declaration and its
# actual one are redeclarations, which leaves much of their code unresolved.
# KOTLINC compiles the patch (default: kotlinc on PATH, else the Kotlin
# compiler on the class path build.sh wrote). kc gets the same fragments,
# -Ddetekt.fragments, which it checks as K2 checks each one.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
# kotlinc ARGS... runs $KOTLINC, kotlinc on PATH, or else kotlin-compiler
# from build.sh's classpath.txt, the one detekt on kc was compiled with.
kotlinc() {
	if [ -n "${KOTLINC:-}" ]; then
		"$KOTLINC" "$@"
	elif type -P kotlinc >/dev/null; then
		"$(type -P kotlinc)" "$@"
	else
		local cp
		cp=$(tr ':' '\n' <"${KC_DETEKT_OUT:-$here/../build}/classpath.txt" |
			grep -E '/(kotlin-compiler|kotlin-stdlib|kotlin-reflect|kotlinx-coroutines-core-jvm|annotations)-[^/]*\.jar$' | paste -sd:)
		java -Xmx3g -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler "$@"
	fi
}
runs=${RUNS:-5}
out=$1
shift
[ "$1" = -- ] && shift
stock=${STOCK_JAR:?STOCK_JAR names detekt-cli-*-all.jar}
mkdir -p "$out"
java_home=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}
stock_cmd=(-jar "$stock")
if [ -n "${STOCK_FRAGMENTS:-}" ]; then
	patch=$out/stock-mpp
	if [ ! -f "$patch/dev/detekt/core/settings/EnvironmentFacade.class" ]; then
		kotlinc -no-stdlib -no-reflect -cp "$stock" -jvm-target 17 -api-version 2.2 -language-version 2.2 \
			-opt-in=org.jetbrains.kotlin.analysis.api.KaExperimentalApi -nowarn \
			-d "$patch" "$here/stock-mpp/EnvironmentAware.kt"
	fi
	stock_cmd=("-Ddetekt.fragments=$STOCK_FRAGMENTS" -cp "$patch:$stock" dev.detekt.cli.Main)
	export KC_JAVA_OPTS="-Ddetekt.fragments=$STOCK_FRAGMENTS ${KC_JAVA_OPTS:-}"
fi

# measure LOG COMMAND... runs COMMAND with its output in LOG.out and
# LOG.err, and writes its wall time in milliseconds to LOG.ms and its peak
# resident set in kilobytes to LOG.kb: the largest of its processes', which
# is the JVM's (run.sh execs java).
measure() {
	python3 -c 'import resource, subprocess, sys, time
log = sys.argv[1]
with open(log + ".out", "w") as out, open(log + ".err", "w") as err:
    start = time.monotonic()
    subprocess.call(sys.argv[2:], stdout=out, stderr=err)
    ms = (time.monotonic() - start) * 1000
kb = resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss
if sys.platform == "darwin":
    kb //= 1024  # bytes there
open(log + ".ms", "w").write("%d\n" % ms)
open(log + ".kb", "w").write("%d\n" % kb)' "$@"
}
run() { # name index
	local log=$out/$1.$2
	if [ "$1" = stock ]; then
		measure "$log" "$java_home/bin/java" -Xss8m "${stock_cmd[@]}" --parallel "${args[@]}" -r "checkstyle:$log.xml"
	else
		measure "$log" "$here/../run.sh" "${args[@]}" -r "checkstyle:$log.xml"
	fi
}
args=("$@")

run stock warm
run kc warm
for i in $(seq 1 "$runs"); do
	run stock "$i"
	run kc "$i"
done

findings() {
	python3 -c 'import sys, xml.etree.ElementTree as ET
t = ET.parse(sys.argv[1]).getroot()
for f in t.iter("file"):
    for e in f.iter("error"):
        print(":".join((f.get("name"), e.get("line"), e.get("column"), e.get("source"))))' "$1" | sort
}
stat() { # name → "median min max" in seconds
	cat "$out/$1".[0-9]*.ms | sort -n | awk '{a[NR] = $1} END {printf "%.2f %.2f %.2f", a[int((NR + 1) / 2)] / 1000, a[1] / 1000, a[NR] / 1000}'
}
findings "$out/kc.1.xml" >"$out/kc.txt"
findings "$out/stock.1.xml" >"$out/stock.txt"
comm -23 "$out/stock.txt" "$out/kc.txt" >"$out/only-stock.txt"
comm -13 "$out/stock.txt" "$out/kc.txt" >"$out/only-kc.txt"
same=yes
for i in $(seq 1 "$runs"); do
	findings "$out/kc.$i.xml" | cmp -s - "$out/kc.txt" || same="NO (run $i)"
done
mem() { # name → median peak resident set in MB
	cat "$out/$1".[0-9]*.kb | sort -n | awk '{a[NR] = $1} END {printf "%.0f", a[int((NR + 1) / 2)] / 1024}'
}
read -r sm smin smax <<<"$(stat stock)"
read -r km kmin kmax <<<"$(stat kc)"
printf '%-6s %8s %8s %8s %9s %s\n' "" median min max "peak RSS" findings
printf '%-6s %7ss %7ss %7ss %6s MB %d\n' stock "$sm" "$smin" "$smax" "$(mem stock)" "$(wc -l <"$out/stock.txt")"
printf '%-6s %7ss %7ss %7ss %6s MB %d, the same in every run: %s, matching stock: %d\n' kc "$km" "$kmin" "$kmax" \
	"$(mem kc)" "$(wc -l <"$out/kc.txt")" "$same" "$(comm -12 "$out/kc.txt" "$out/stock.txt" | wc -l)"
python3 -c 'import sys; print("speedup %.2fx" % (float(sys.argv[1]) / float(sys.argv[2])))' "$sm" "$km"
