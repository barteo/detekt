# detekt on kc

This branch (`kc-analysis-api`) is detekt's tag `v2.0.0-alpha.6` plus kc's
changes to it, one commit each, and the commits adding this directory. With
the changes, detekt-cli analyzes on
[kc](https://github.com/barteo/kotlin-compiler-go)'s Analysis API session
(`jvm/kc-aa`'s `KcStandalone`) instead of the Analysis API's standalone one.
kc answers the session from its own analysis of the sources, in Go, some 5–6×
faster than stock detekt with `--parallel`. [`detekt.md`](detekt.md)
describes how kc answers it, the timings and the differences in findings.

```bash
KC_SRC=<kotlin-compiler-go checkout> kc/build.sh        # build/detekt.jar and build/classpath.txt
kc/run.sh -i src --analysis-mode full -cp ... --jdk-home ... [-opt-in=...]
KC_SRC=<kotlin-compiler-go checkout> kc/build.sh test   # the fixture's findings against test/want.txt
```

## Build

- **`build.sh`** compiles the modules detekt-cli runs with kotlinc 2.4.21, one
  at a time, against kc's Analysis API 2.4.21 jar (kc's `jvm/aa-api`) and
  `kc-aa.jar`. The modules are the API, core, parser, psi utilities, metrics,
  tooling, utils, the rule sets, the reports and the command line.
- No Gradle is involved. It does two things detekt's Gradle build does:
  - It writes detekt-api's `BuildConfig`.
  - It runs the Poko compiler plugin on detekt-api.
- Kotlin 2.4.21 puts two compiler APIs detekt uses behind opt-ins, so the
  build passes those `-opt-in`s.
- **kc:** `build.sh` takes it from `KC_SRC`, as it is. Without `KC_SRC`, it
  checks out `KC_COMMIT` (pinned in `build.sh`) into `build/kc`. kc's
  `jvm/kc-aa/build.sh` builds `kc-aa.jar` and `libkc.so` there, which needs
  Go and Java 21.
- `KC_DETEKT_OUT` puts the build somewhere other than `kc/build`. kc's
  `jvm/detekt/build.sh` uses it to build this branch at a pinned commit into
  its own tree, for its CI.

## Running

- **`run.sh`** takes detekt-cli's arguments. Compiler options, such as
  `-opt-in`, go last. `KC_DETEKT_OUT` names the build it runs, as for
  `build.sh`. From a kc checkout, on the build kc's `jvm/detekt/build.sh`
  made:

  ```bash
  KC_DETEKT_OUT=jvm/detekt/build jvm/detekt/build/detekt/kc/run.sh -i src --analysis-mode full -cp ... --jdk-home ...
  ```

- It runs detekt with `--parallel`, a class-data sharing archive and the
  parallel collector. The run is CPU-bound on all cores, where G1's barriers
  and concurrent work cost more than the parallel collector's pauses.
  `KC_JAVA_OPTS` adds JVM options, and one naming a collector replaces it.
  An archive under 8 MB, written by a run that stopped early, is deleted.
- Go's runtime runs in the JVM's process, so `run.sh` preloads the JDK's
  `libjsig.so`. That chains Go's signal handlers with the JVM's.
- `-Ddetekt.fragments=common=DIR;jvm=DIR:common` names a multiplatform
  module's fragments: each one's source roots and the fragments it refines
  (`0009`). kc then checks the code of each fragment as K2 checks it,
  against the `expect` declarations whose `actual` ones it doesn't see.
  Without it, kc analyzes all the roots as one module, as plain detekt-cli
  does, where an `expect` declaration and its `actual` one clash.
- `-Dkc.trace=true` prints kc's timings, the Analysis API members it doesn't
  answer and how often it answers the others. `-Dkc.strict=true` makes the
  unanswered ones fail.
- **`build.sh test`** runs `--all-rules` over `test/src` and compares the
  findings, one `file:line:column rule` per line, with `test/want.txt`, which
  is what stock detekt-cli finds there. `DETEKT_UPDATE=1` rewrites it. It
  then runs over the multiplatform fixture `mpp`: as one module, against
  `mpp/want-plain.txt`, what plain stock finds, and with its fragments,
  against `mpp/want-mpp.txt`, what multiplatform stock finds, less the stock
  findings `mpp/known-plain.txt` lists. Those come from stock only. The
  `detekt on kc` workflow runs it against `KC_COMMIT`, and kc's CI runs it
  against each of kc's pull requests.

## Comparing with stock

**`bench/vs-stock.sh`** times stock detekt-cli with `--parallel` against
`run.sh`, round robin, and compares their findings, one
`file:line:column rule` each:

```bash
STOCK_JAR=detekt-cli-2.0.0-alpha.6-all.jar RUNS=5 kc/bench/vs-stock.sh out-dir -- -i src --analysis-mode full --all-rules -cp ... --jdk-home ...
```

- **Plain stock** is detekt-cli as released. It analyzes all the source
  roots as one module. There, an `expect` declaration and its `actual` one
  are redeclarations of each other: much of the bodies of `actual` classes
  doesn't resolve, and calls of an `expect` function with an `actual` one
  are ambiguous. So on kotlinx-coroutines-core stock reports
  `DefaultExecutor`'s private constants, which are used, as unused, and
  misses findings in the code it leaves unresolved.
- **Multiplatform stock**, with `STOCK_FRAGMENTS=common=DIR;jvm=DIR:common`,
  gets a source module per fragment, each depending on the fragments it
  refines, as Gradle's multiplatform compilations do. That's
  `bench/stock-mpp`, stock's `EnvironmentAware.kt` patched, compiled by
  `KOTLINC` (default: `kotlinc` on `PATH`). `run.sh` then gets the same
  fragments, `-Ddetekt.fragments`.

kc matches either one: without fragments, plain stock's one module, and
with them, multiplatform stock. [`detekt.md`](detekt.md) has the results
and the differences that remain.

## The changes

They are this branch's commits on top of the tag, numbered `0001`–`0010` here
in their order. `0001`–`0008` come before the commits adding `kc/`, the
others after them. Each commit's message says
why it's needed.

- `0001` replaces detekt's `buildStandaloneAnalysisAPISession` with
  `KcStandalone.open`. It passes the module's source roots, class path,
  friend paths, JDK home, JVM target, `-opt-in`s and language settings, and
  takes the session's `KtFile`s.
- `0002` makes the rules that read a compiler warning match it by factory
  name, such as `UNNECESSARY_SAFE_CALL`, not by FIR's `KaFirDiagnostic`
  classes, so that they read kc's `directDiagnostics`.
- `0003` follows `JavaClassFinderImpl`'s constructor in kotlin-compiler 2.4.21.
- `0004` lets the rules that need no types run while kc analyzes, with
  `-Dkc.overlap=true`. It then skips `ValidateClasspath`, whose diagnostics
  kc prints itself, and with `--parallel` runs those rules before the
  type-resolution rules, largest files first. It is off by default: on 4
  cores it competes with kc's check and measured no faster.
- `0005` starts kc's check in detekt-cli's `Runner`, as soon as the
  arguments are parsed (`KcStandalone.prestart`), while detekt reads its
  configuration and the session builds its IntelliJ environment. The session
  takes the check over when it gets the same module.
- `0006` makes `DetektVisitor`'s walk step over the leaves of the tree
  (tokens, white space and comments) for a visitor that overrides none of
  `visitElement`, `visitWhiteSpace`, `visitComment` and `visitPlainText`.
  Most of a tree's elements are leaves, and every rule walks every file.
  `-Ddetekt.visitLeaves=true` walks everything. It speeds up stock detekt
  too.
- `0007` makes each rule's path filters once, not for each file.
- `0008` reads each annotated element's suppressions once, cached per file.
- `0009` passes the module's multiplatform fragments, `-Ddetekt.fragments`,
  to the session and to the early check, and adds `-Xmulti-platform` when
  there are any.
- `0010` gives the early check the JVM target the session opens with. Without
  it, the session never took the check over and checked the module again.

## Changing detekt on kc

1. Edit and commit on this branch, one commit per change, on top. A change to
   the build, the fixture or the benchmark goes in `kc/`. Don't rewrite the
   branch: kc's `jvm/detekt/build.sh` pins one of its commits, which a force
   push would leave unreachable.
2. Run `KC_SRC=<kc checkout> kc/build.sh test`. From kc's side,
   `DETEKT_SRC=<this clone> jvm/detekt/build.sh test` does the same.
3. Push, and set `DETEKT_COMMIT` in kc's `jvm/detekt/build.sh` to the new
   head, so that kc's CI checks kc against it.
4. When kc changes what detekt depends on, set `KC_COMMIT` here to a kc
   commit that has it, so that this branch's CI follows.
