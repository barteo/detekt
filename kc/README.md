# detekt on kc

This branch (`kc-analysis-api`) is detekt's tag `v2.0.0-alpha.6` plus kc's
changes to it, one commit each. With them, detekt-cli analyzes on
[kc](https://github.com/barteo/kotlin-compiler-go)'s Analysis API session
(`jvm/kc-aa`'s `KcStandalone`) instead of the Analysis API's standalone one.
kc answers the session from its own analysis of the sources, in Go, some 5–6×
faster than stock detekt with `--parallel`. kc's
[`docs/detekt.md`](https://github.com/barteo/kotlin-compiler-go/blob/main/docs/detekt.md)
describes the design, the timings and the differences in findings.

```bash
KC_SRC=<kotlin-compiler-go checkout> kc/build.sh        # build/detekt.jar and build/classpath.txt
kc/run.sh -i src --analysis-mode full -cp ... --jdk-home ... [-opt-in=...]
KC_SRC=<kotlin-compiler-go checkout> kc/build.sh test   # the fixture's findings against test/want.txt
```

- **`build.sh`** compiles the modules detekt-cli runs with kotlinc 2.4.21,
  against kc's Analysis API jar and `kc-aa.jar`, without Gradle. It writes
  detekt-api's `BuildConfig` and runs the Poko plugin on detekt-api, as
  detekt's Gradle build does.
- **kc:** `build.sh` takes it from `KC_SRC`, as it is. Without `KC_SRC`, it
  checks out `KC_COMMIT` (pinned in `build.sh`) into `build/kc`. kc's
  `jvm/kc-aa/build.sh` builds `kc-aa.jar` and `libkc.so` there, which needs
  Go and Java 21.
- **`run.sh`** runs detekt with `--parallel`, a class-data sharing archive
  and the parallel garbage collector. It preloads `libjsig.so`, so Go's
  signal handlers chain with the JVM's. `KC_JAVA_OPTS` adds JVM options:
  `-Dkc.trace=true` prints kc's timings and the Analysis API members it
  doesn't answer, and `-Dkc.strict=true` makes those fail.
- **`build.sh test`** runs `--all-rules` over `test/src` and compares the
  findings, one `file:line:column rule` per line, with `test/want.txt`, which
  is what stock detekt-cli finds there. `DETEKT_UPDATE=1` rewrites it.
- **`bench/vs-stock.sh`** times stock detekt-cli with `--parallel` against
  `run.sh`, round robin, and compares their findings:

  ```bash
  STOCK_JAR=detekt-cli-2.0.0-alpha.6-all.jar RUNS=5 kc/bench/vs-stock.sh out-dir -- -i src --analysis-mode full --all-rules -cp ... --jdk-home ...
  ```

  With `STOCK_FRAGMENTS=common=DIR;jvm=DIR:common`, stock gets a source
  module per fragment, each depending on the fragments it refines, as
  Gradle's multiplatform compilations do. That's `bench/stock-mpp`, stock's
  `EnvironmentAware.kt` patched, compiled by `KOTLINC` (default: `kotlinc`
  on `PATH`). Plain detekt-cli puts all the roots in one module, where an
  `expect` declaration and its `actual` one clash.
- `KC_DETEKT_OUT` puts the build somewhere other than `kc/build`. kc's
  `jvm/detekt/build.sh` uses it to build this branch at a pinned commit into
  its own tree, for its CI.

## Changing detekt on kc

1. Commit the change on this branch, one commit per change, and run
   `KC_SRC=<kc checkout> kc/build.sh test`.
2. Push, and set `DETEKT_COMMIT` in kc's `jvm/detekt/build.sh` to the new head,
   so that kc's CI runs it.
3. When kc changes what detekt depends on, set `KC_COMMIT` here to a kc commit
   that has it.
