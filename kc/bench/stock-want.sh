#!/usr/bin/env bash
# stock-want.sh writes the findings build.sh test compares kc's with: what
# stock detekt-cli, $STOCK_JAR, finds with --all-rules and type resolution
# over the fixtures, one "file:line:column rule" per line, paths relative
# to the fixture's root:
#
#	STOCK_JAR=detekt-cli-<version>-all.jar kc/bench/stock-want.sh
#
# Stock is detekt-cli built from detekt's main
# (./gradlew :detekt-cli:shadowJar) at the commit this branch's detekt is
# on, so that the differences left are kc's, not changes in detekt.
#
# It writes test/want.txt (test/src), mpp/want-plain.txt (kc/mpp as one
# module, as plain detekt-cli analyzes it) and mpp/want-mpp.txt (a source
# module per fragment, with bench/stock-mpp, as vs-stock.sh's
# STOCK_FRAGMENTS). The class path is the stdlib build.sh's fixtures use,
# from its classpath.txt in $KC_DETEKT_OUT (default kc/build).
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
kc=$(cd "$here/.." && pwd)
stock=${STOCK_JAR:?STOCK_JAR names detekt-cli-*-all.jar}
out=${KC_DETEKT_OUT:-$kc/build}
java_home=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}
[ -s "$out/classpath.txt" ] || { echo "stock-want.sh: run build.sh first" >&2; exit 1; }
stdlib=$(tr ':' '\n' <"$out/classpath.txt" | grep -E '/kotlin-stdlib-[^/]*\.jar$' | head -1)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# The patch for a module per fragment, compiled as vs-stock.sh does.
cp=$(tr ':' '\n' <"$out/classpath.txt" |
	grep -E '/(kotlin-compiler|kotlin-stdlib|kotlin-reflect|kotlinx-coroutines-core-jvm|annotations)-[^/]*\.jar$' | paste -sd:)
"$java_home/bin/java" -Xmx3g -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp "$stock" \
	-jvm-target 17 -api-version 2.2 -language-version 2.2 -opt-in=org.jetbrains.kotlin.analysis.api.KaExperimentalApi -nowarn \
	-d "$work/stock-mpp" "$here/stock-mpp/EnvironmentAware.kt"

# want NAME ROOT WANT INPUTS [FRAGMENTS] runs stock over INPUTS and writes
# its findings, relative to ROOT, to WANT.
want() {
	local name=$1 root=$2 want=$3 inputs=$4 fragments=${5:-} cmd
	if [ -n "$fragments" ]; then
		cmd=("-Ddetekt.fragments=$fragments" -cp "$work/stock-mpp:$stock" dev.detekt.cli.Main)
	else
		cmd=(-jar "$stock")
	fi
	"$java_home/bin/java" -Xss8m "${cmd[@]}" -i "$inputs" --analysis-mode full --all-rules -cp "$stdlib" \
		--jdk-home "$java_home" -r checkstyle:"$work/$name.xml" >"$work/$name.log" 2>&1 || true
	[ -s "$work/$name.xml" ] || { cat "$work/$name.log" >&2; echo "stock-want.sh: stock wrote no report on $name" >&2; exit 1; }
	python3 -I - "$work/$name.xml" "$root" >"$want" <<-'EOF'
	import os, sys, xml.etree.ElementTree as ET
	root = os.path.realpath(sys.argv[2])
	out = []
	for f in ET.parse(sys.argv[1]).getroot().iter("file"):
	    name = os.path.relpath(os.path.realpath(f.get("name")), root)
	    for e in f.iter("error"):
	        out.append(f"{name}:{e.get('line')}:{e.get('column')} {e.get('source').split('.')[-1]}")
	print("\n".join(sorted(out)))
	EOF
	echo "stock-want.sh: $want, $(wc -l <"$want") findings"
}

want src "$kc/test/src" "$kc/test/want.txt" "$kc/test/src"
want mpp-plain "$kc/mpp" "$kc/mpp/want-plain.txt" "$kc/mpp/common:$kc/mpp/jvm"
want mpp "$kc/mpp" "$kc/mpp/want-mpp.txt" "$kc/mpp/common:$kc/mpp/jvm" \
	"common=$kc/mpp/common;jvm=$kc/mpp/jvm:common"
