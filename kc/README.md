# detekt on kc

This branch (`kc-analysis-engine`) is detekt's `main` plus its pluggable
analysis engine, and the commits adding this directory. detekt-cli analyzes
through an `AnalysisEngine` (`detekt-kotlin-analysis-engine`), and this
build's is `KcAnalysisEngine` (`detekt-kotlin-analysis-engine-kc`), which
opens [kc](https://github.com/barteo/kotlin-compiler-go)'s Analysis API session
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

- **`build.sh`** compiles the modules detekt-cli runs with kotlinc of kc's
  Kotlin version (2.5.0 at kc 2.5.0-1), one at a time, against kc's Analysis
  API jar of that version (kc's `jvm/aa-api`) and `kc-aa.jar`. The modules are the API, core, parser, psi utilities, metrics,
  tooling, utils, the analysis engine and its kc implementation, the rule
  sets, the reports and the command line.
- No Gradle is involved. It does two things detekt's Gradle build does:
  - It writes detekt-api's `BuildConfig`.
  - It runs the Poko compiler plugin on detekt-api.
- Kotlin 2.5.0, which kc is on, puts two compiler APIs detekt uses
  behind opt-ins, so the build passes those `-opt-in`s. Its PSI makes `KtElement.reference` a
  deprecation error: the three style rules that use it suppress
  `DEPRECATION_ERROR` too.
- **kc:** `build.sh` takes it from `KC_SRC`, as it is. Without `KC_SRC`, it
  checks out `KC_VERSION` into `build/kc`: a kc release, the tag it is
  published under (`2.5.0-1`), or a commit. `build.sh` pins the release
  `libs.versions.toml` names, and the environment's overrides it
  (`KC_VERSION=<commit> kc/build.sh test`). The
  Kotlin version of the Analysis API, `kotlin-compiler` and the stdlib it
  builds with is kc's, `VERSION` in kc's `jvm/ksp/build.sh`. kc's
  `jvm/kc-aa/build.sh` builds `kc-aa.jar` and `libkc.so` there, which needs
  Go and Java 21.
- `DETEKT_SRC` compiles another checkout of detekt instead of this one, such
  as a worktree of `main`, which has kc's integration but not `kc/`
  (`git worktree add ../detekt-main main`, then
  `DETEKT_SRC=../detekt-main kc/build.sh test`). The fixtures stay this
  checkout's.
- `KC_DETEKT_OUT` puts the build somewhere other than `kc/build`. kc's
  `jvm/detekt/build.sh` uses it to build this branch at a pinned commit into
  its own tree, for its CI.

## Gradle build

detekt's Gradle build depends on kc's published artifacts
(kotlin-compiler-go's `jvm/publish`) instead of JetBrains' Analysis API:

- `detekt-kotlin-analysis-api` is `io.github.barteo.kc:kc-aa` (version `kc`
  in `gradle/libs.versions.toml`), which brings `kc-aa-api`, the Analysis API
  2.5.0, and `kotlin-compiler` 2.5.0. It brings libkc's natives jar for the
  host at runtime; `-Pkc.natives=linux-x86_64,macos-aarch64,...` names other
  platforms. `detekt-kotlin-analysis-api-standalone` is gone, and so is the
  JetBrains repository: `detekt-kotlin-analysis-engine-kc` is the engine
  `detekt-core` takes at runtime.
- The tests analyze on kc too: `KotlinAnalysisApiEngine` (detekt-test-utils)
  writes each snippet to a directory of its own and opens a `KcStandalone`
  session over it. `KtTestCompiler` and the documentation generator need only
  PSI; they take their project from a session without sources.
- The Analysis API and `kotlin-compiler` are 2.5.0 throughout (the Kotlin
  Gradle plugin that compiles detekt stays on 2.4.21), and
  `module.gradle.kts` passes the opt-ins `build.sh` passes.
- kc's artifacts come from Maven Central, at the release `libs.versions.toml`
  names (2.5.0-1, kc at 8e3dfda), which `KC_VERSION` in `build.sh` pins too.
  To try an unreleased kc, publish it with kc's `jvm/kc-aa/package.sh` and
  `gradle -p jvm/publish publishToMavenLocal` (`KC_VERSION=<version>`), and
  add `mavenLocal()` to `settings.gradle.kts`'s repositories.

### The tests on kc

`./gradlew test` on kc (kc's main at #250 with #242, and the change of
#252, which gives the IntelliJ environment only directories and Java files
as Java source roots; barteo/kotlin-compiler-go): 7,807 tests, 163 fail, all but one in the rule
sets. Run with `-Dkc.strict=true` (through `JAVA_TOOL_OPTIONS`), a member kc
doesn't answer throws, which names it:

| Unanswered member | Failing tests |
| --- | --- |
| `defaultType` of a type alias symbol | 14 (SuspendFunSwallowedCancellation, InstanceOfCheckForException) |
| `getApplicableAnnotationTargets(KaClassSymbol)` | 8 (CollapseAnnotationUseSiteTargets) |
| library `KaKotlinPropertySymbol.isVal` | 7 (ForbiddenMethodCall) |
| library `KaValueParameterSymbol.hasDefaultValue` | 5 (ExplicitCollectionElementAccessMethod) |
| `resolveCall(KtPropertyDelegate)` | 4 (CanBeNonNullable) |
| `expectedType` | 2 (SuspendFunSwallowedCancellation) |
| `computeMissingCases(KtWhenExpression)` | 1 (OptionalUnit) |

The other 121 get an answer that differs from stock's, most in
IgnoredJavaDefaultMethod (16), UnnecessaryCompanionObjectAccess (10),
UnnecessaryInnerClass (8), NullCheckOnMutableProperty (8),
UnnecessaryFullyQualifiedName, LeakingSessionBoundType, UnnecessaryApply and
MapGetWithNotNullAssertionOperator (6 each). Outside the rule sets,
`KotlinAnalysisApiEngineTest` expects an error under explicit API mode,
which kc doesn't check.

What kc needs besides:

- **PSI mutation.** Kotlin PSI 2.5.0's own mutations (`addAnnotationEntry`,
  `delete` and others) throw without a `KtPsiMutationService`, which nothing
  in kotlin-compiler 2.5.0 implements (Kotlin's main falls back to plain
  PSI changes). detekt's rules don't use them, but a custom rule that
  corrects code with them fails on kc.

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
  is what stock detekt-cli, built from detekt's `main`, finds there. It
  then runs over the multiplatform fixture `mpp`: as one module, against
  `mpp/want-plain.txt`, what plain stock finds, and with its fragments,
  against `mpp/want-mpp.txt`, what multiplatform stock finds. The want
  files come from stock only (`bench/stock-want.sh`);
  `test/known-want.txt`, `mpp/known-plain.txt` and `mpp/known-mpp.txt` list
  kc's known differences, each with its reason. The
  `detekt on kc` workflow runs it against `KC_VERSION`, and kc's CI runs it
  against each of kc's pull requests.

## Comparing with stock

**`bench/vs-stock.sh`** times stock detekt-cli with `--parallel` against
`run.sh`, round robin, and compares their findings, one
`file:line:column rule` each:

```bash
STOCK_JAR=detekt-cli-<version>-all.jar RUNS=5 kc/bench/vs-stock.sh out-dir -- -i src --analysis-mode full --all-rules -cp ... --jdk-home ...
```

- **Stock** is detekt-cli built from detekt's `main`, on the Analysis API's
  standalone session (FIR), at the commit the detekt on kc is on:
  `./gradlew :detekt-cli:shadowJar` there. A release would differ from kc
  by every change in detekt since, which no fix in kc can close.
- **Plain stock** analyzes all the source roots as one module. There, an
  `expect` declaration and its `actual` one are redeclarations of each
  other: much of the bodies of `actual` classes doesn't resolve, and calls
  of an `expect` function with an `actual` one are ambiguous, so stock
  misses findings in the code it leaves unresolved.
- **Multiplatform stock**, with `STOCK_FRAGMENTS=common=DIR;jvm=DIR:common`,
  gets a source module per fragment, each depending on the fragments it
  refines, as Gradle's multiplatform compilations do. That's
  `bench/stock-mpp`, stock's `EnvironmentAware.kt` patched, compiled by
  `KOTLINC` (default: `kotlinc` on `PATH`, else the Kotlin compiler on
  `build.sh`'s class path). `run.sh` then gets the same fragments,
  `-Ddetekt.fragments`.
- **`bench/stock-want.sh`** (`STOCK_JAR=...`) writes the fixtures' want
  files, `test/want.txt` and `mpp/want-*.txt`, from the same stock.

kc matches either one: without fragments, plain stock's one module, and
with them, multiplatform stock. [`detekt.md`](detekt.md) has the results
and the differences that remain.

## The changes

They are this branch's commits on top of the tag, numbered `0001`–`0009` here
in their order. `0001`–`0008` come before the commits adding `kc/`, `0009`
after them. Each commit's message says why it's needed.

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

## Changing detekt on kc

1. Edit and commit on this branch, one commit per change, on top. A change to
   the build, the fixture or the benchmark goes in `kc/`. Don't rewrite the
   branch: kc's `jvm/detekt/build.sh` pins one of its commits, which a force
   push would leave unreachable.
2. Run `KC_SRC=<kc checkout> kc/build.sh test`. From kc's side,
   `DETEKT_SRC=<this clone> jvm/detekt/build.sh test` does the same.
3. Push, and set `DETEKT_COMMIT` in kc's `jvm/detekt/build.sh` to the new
   head, so that kc's CI checks kc against it.
4. When kc changes what detekt depends on, set `KC_VERSION` here to a kc
   release, or else a commit, that has it, so that this branch's CI follows.
