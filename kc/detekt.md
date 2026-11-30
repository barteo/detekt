# How detekt runs on kc

detekt 2.0 resolves types through the Kotlin Analysis API (AA) in standalone
mode. This branch builds detekt-cli from its sources, with a few changes
([README.md](README.md#the-changes)), on
[kc's Analysis API](https://github.com/barteo/kotlin-compiler-go/blob/main/docs/analysis-api.md)
(kc's `jvm/kc-aa`, the same implementation kc's KSP backend uses) instead of
FIR. kc answers detekt's questions from its
[analysis facts](https://github.com/barteo/kotlin-compiler-go/blob/main/docs/psi.md).

## Results

Both were run with `--analysis-mode full --all-rules` on a 4-core machine with
15 GB of memory and JDK 21. Stock is the released
`detekt-cli-2.0.0-alpha.6-all.jar` with `--parallel`. "On kc" is `run.sh`,
which runs the rules with `--parallel`, built from this branch: detekt's
`main` as of 2026-11-29, newer than alpha.6, on kc at `KC_COMMIT` (0dd3a4d).
Both used the same inputs, class path and `-opt-in`s.

| Target | Files | Stock, `--parallel` | On kc | Speedup | Peak memory, stock | Peak memory, on kc | Findings that match stock | Multiplatform stock |
|:---|---:|---:|---:|---:|---:|---:|---:|---:|
| kotlinpoet 2.4.0 (`commonMain`, `jvmMain`) | 39 | 18.8 s | 3.8 s | 4.9× | 605 MB | 537 MB | 1593 of 1597 (99.7%) | 1597 of 1601 (99.8%) |
| kotlinx-coroutines-core 1.11.0 (`common`, `concurrent`, `jvm`) | 169 | 29.2 s | 6.9 s | 4.3× | 829 MB | 865 MB | 2744 of 2778 (98.8%) | 2756 of 2763 (99.7%) |

- Each time is the median of 5 runs, stock's and kc's round robin
  ([`bench/vs-stock.sh`](bench/vs-stock.sh)), after a first run of each that
  writes kc's class-data sharing archive. Stock's runs took 18.2 to 19.5 s and
  28.9 to 29.8 s, kc's 3.7 to 3.9 s and 6.5 to 7.0 s. Multiplatform stock took
  19.0 s and 30.9 s.
- Peak memory is the median of the runs' largest resident set of the JVM
  process. Both JVMs have the default heap limit. kc's includes the Go
  runtime's heap, which libkc allocates in the same process. Multiplatform
  stock's was 631 MB and 815 MB.
- kc's findings are the same in every run, and the same serially and with
  `--parallel`. Stock's are the same in every run too.

A finding matches when its file, line, column and rule are the same. kc
reports more findings than stock, 1608 and 2854, mostly because it runs a
newer detekt: 10 of its rules aren't in alpha.6, and others have changed.

Plain stock analyzes all the source roots as one module, where an `expect`
declaration and its `actual` one clash. "Multiplatform stock" has a source
module per fragment, as Gradle's multiplatform compilations do
([README.md](README.md#comparing-with-stock)).

Against multiplatform stock, on kotlinpoet, every difference is a change in
detekt since alpha.6:
- kc has 11 findings more. 7 are of rules that alpha.6 doesn't have: 5
  `OneTopLevelClassOrObjectPerFile`, an `UnnecessaryCompanionObjectAccess` and
  an `EqualsWithHashCodeUseSameFields`. 4 are `OutdatedDocumentation` findings
  that stock reports once at the same place: the rule now reports each
  outdated tag on its own
  ([detekt#9229](https://github.com/detekt/detekt/pull/9229)).
- kc lacks 4: 3 `NullableBooleanCheck` outside conditions, which the rule no
  longer reports by default
  ([detekt#9724](https://github.com/detekt/detekt/pull/9724)), and an
  `ImplicitDefaultLocale` on a `%s` format
  ([detekt#9442](https://github.com/detekt/detekt/pull/9442)).

On kotlinx-coroutines-core, kc has 98 findings more and lacks 7:
- 71 are of rules that alpha.6 doesn't have: 60
  `OneTopLevelClassOrObjectPerFile`, 8 `MissingStackTraceRecoverable`, 2
  `UnnecessaryChainedSafeCall` and an `UnnecessarySubjectlessWhen`.
- 17 more and 3 fewer are of rules that have changed since: 8
  `OutdatedDocumentation`
  ([detekt#9229](https://github.com/detekt/detekt/pull/9229)); 5
  `RedundantVisibilityModifier` on `internal` constructors of `internal`
  classes ([detekt#9789](https://github.com/detekt/detekt/pull/9789)); 4
  `UnnecessaryFullyQualifiedName` where the simple name would be the
  declaration itself, as in `actual typealias Runnable = java.lang.Runnable`
  ([detekt#9581](https://github.com/detekt/detekt/pull/9581)); and 3
  `NullableBooleanCheck` fewer
  ([detekt#9724](https://github.com/detekt/detekt/pull/9724)).
- 9 more are `SuspendFunSwallowedCancellation`. The rule has changed how it
  resolves calls ([detekt#9739](https://github.com/detekt/detekt/pull/9739)),
  and which of that and kc makes the difference hasn't been traced.
- The rest are kc's. kc lacks 2 `UnnamedParameterUse` in common code and an
  `UnreachableCode` that kotlinc doesn't report, for the reasons under
  [Differences](#differences), and an `InstanceOfCheckForException` in
  `Errors.kt`, not traced yet. It has an `UnusedParameter` more: in
  `AbstractCoroutine.start`, `start(block, receiver, this)` calls the
  parameter `start`'s `invoke`, which kc doesn't count as a use.

Against plain stock, the same differences remain, and the clash adds some. On
kotlinpoet, kc has 4 `UnnamedParameterUse` more, all in `actual` classes. On
kotlinx-coroutines-core, it has 12 findings more and lacks 27 more: 20
`UnusedPrivateProperty`, 5 `VarCouldBeVal` and 2 `UnreachableCode`.

Most of the time kc saves is stock's `ValidateClasspath` step, where stock
collects diagnostics on every file, which is full FIR resolution. kc reports
its errors when it analyzes the sources.

## How it works

```
detekt-cli (this branch)      jvm/kc-aa                              Go: libkc.so
  EnvironmentAware ──► KcStandalone.open: PSI, project
  rules: analyze(e){} ──► KcSessionProvider ─► KaSession proxy   JNI   internal/kaops
                          KcAnalysis + KcLint: symbols,       ◄──►      └─ analysis/ka
                          types, calls, facts                             (check + facts)
                          real KtFile PSI ↔ kc psi node index
```

**Entry points.** detekt calls kc-aa in three places:
- `KcStandalone.open` replaces detekt's
  `buildStandaloneAnalysisAPISession` (`0001`). It takes a
  `KcModuleConfig`: the module's source roots, class path, friend paths,
  JDK home, JVM target, `-opt-in`s and language settings. Its `Session`
  holds the IntelliJ project and the module's `KtFile`s.
- `KcStandalone.prestart` starts kc's check as soon as detekt-cli has
  parsed its arguments (`0005`), while detekt reads its configuration and
  the session builds its IntelliJ environment. `open` takes the check over
  when it gets the same module.
- The rules that read a compiler warning match it by factory name, such as
  `UNNECESSARY_SAFE_CALL`, not by FIR's `KaFirDiagnostic` classes (`0002`),
  so they read kc's `directDiagnostics`.

**Analysis.**
- When detekt opens the session, kc's ka operations open the module with
  facts on, on a background thread. One check of all the sources, read from
  disk, builds both the model KSP uses and package analysis's facts per
  file. Meanwhile a small pool parses the PSI, and then decodes each file's
  facts. The first `analyze` waits for the check and the round.
  - If the sources don't compile, kc prints the errors and the session has
    no facts, so detekt's type-resolution rules see no types.
  - Otherwise, each file's facts are joined with its PSI when a rule first
    asks about the file. The facts are keyed by `psi` node: types, symbols,
    resolved calls with argument mappings, smart casts, and whether an
    expression is used as one.
- Symbols and types are kc-aa's own, the ones KSP sees. Source declarations
  come from the round's PSI index. Library classes and callables come from the
  class path.
- `directDiagnostics` reports the warnings the facts tell:
  - `DEPRECATION`
  - `UNNECESSARY_SAFE_CALL`, `UNNECESSARY_NOT_NULL_ASSERTION` and
    `USELESS_ELVIS`, on values that can't be null
  - `CAST_NEVER_SUCCEEDS`
  - `UNREACHABLE_CODE`
- Names, calls and other elements get the references FIR gives them. So
  `mainReference.resolveToSymbol()` resolves through the session.

**PSI.**
- detekt's `KtFile`s are kotlin-compiler 2.4.21's PSI.
- They map to kc's nodes by preorder index. The trees have the same shape,
  and a per-file hash of the kind sequence guards the mapping, as in
  [kc's KSP backend](https://github.com/barteo/kotlin-compiler-go/blob/main/docs/analysis-api.md).

**The Analysis API.**
- `KaSession` is kc-aa's dynamic proxy. Its members dispatch by name and
  parameter types to `KcAnalysis`.
- For a linter's session (`KcStandalone`), a member kc doesn't answer returns
  an empty value: null, false, 0 or an empty collection. Unanswered members
  of symbols and types do the same. KSP's session still fails on them.
- Under `-Dkc.trace=true`, the unanswered members are counted. Under
  `-Dkc.strict=true`, they fail.

## Differences

These are the known causes of the differences that remain:

- **Common code.** kc checks every body against the `actual` declarations,
  as one platform compilation. K2 resolves common code in its own fragment,
  against the `expect` ones. They differ where an `actual typealias` names
  a class with other members: `_state.compareAndSet(a, b)` in common code,
  where `_state` is an `expect class WorkaroundAtomicReference` whose
  actual is `java.util.concurrent.atomic.AtomicReference`, calls a Kotlin
  member under K2 and a Java method on kc. `UnnamedParameterUse` skips
  Java methods, so it misses 2 calls in `StateFlow.kt`.
- **Warnings.** kc reports no warnings of its own. `directDiagnostics` reports
  only what the facts tell. The Analysis API reports the right side of
  `cause?.let { throw it } ?: …` in `MainDispatchers.kt` as unreachable,
  which kotlinc 2.4.21 doesn't, so neither does kc.
- **Substitution overrides.** kc gives a call of an inherited library member
  the origin of FIR's substitution override where the supertype's type
  arguments change the member's signature, as `cache.get(key)` on an
  `object : ClassValue<Ctor>()`. A source member called that way stays the
  declaration.
- **Unanswered members.** On kotlinpoet, `-Dkc.trace` counts only a library
  parameter's `hasDefaultValue`, 2 calls. On kotlinx-coroutines-core, also
  `expectedType` and one class's `superTypes`, 4 calls in all.
- **Subtyping.** `isSubtypeOf` uses kc's supertype lists. It compares type
  arguments only between types of the same class, by the declared variance
  of the stdlib's collections and of the sources' classes.
- **Scopes.** `scopeContext` is built from PSI. It holds the enclosing local
  declarations and class members, the file's explicit imports, and its
  package's top-level declarations. Default imports are left out.
