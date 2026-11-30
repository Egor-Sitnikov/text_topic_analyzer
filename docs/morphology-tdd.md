# Russian morphology: TDD evidence

## Scope and acceptance criteria

Approved implementation replaces the primitive suffix list with Russian Snowball stemming. Exact mode, Unicode normalization (including decomposed ё), sentence barriers, cancellation and position-deduplicated scoring must remain unchanged. All fixtures are synthetic; no private user document is embedded.

Dependency: `com.github.rholder:snowball-stemmer:1.3.0.581.1` (BSD). Maven Central POM was inspected; its only declared dependency is test-scoped JUnit 4.11. The downloaded binary was inspected with the local Java 21 `javap`: `org.tartarus.snowball.ext.russianStemmer` has a public constructor and `stem()`, with inherited public `setCurrent(String)` and `getCurrent()` from `SnowballProgram`. Java 21 compilation and execution succeeded.

## Commands and actual results

Working directory: project root. Before each Gradle command, PowerShell sets:

```powershell
$env:JAVA_HOME = Join-Path $PWD '.tools/jdk-21.0.13.1+2'
$env:GRADLE_USER_HOME = Join-Path $PWD '.tools/gradle-user-home'
```

Test command:

```powershell
& '.\.tools\gradle-8.14.3\bin\gradle.bat' --no-daemon test --tests '*TextAnalyzerTest' --tests '*RussianMorphologyTest'
```

RED before implementation: compiled and ran 16 tests; 4 failed (exit 1, 28 seconds). New failing tests were `inflectedPhrasesMatchSymmetricallyForAllSixTopics`, `encryptionRegressionAndUnrelatedWholeWords`, `concurrentStemmingAndExactRunsDoNotShareMutableState`, and `stemmingPreservesSentenceBarriersAndUniqueCoverage`. Thus the failure was behavioral, not missing dependencies or compilation.

GREEN after dependency and implementation change: 16 tests passed (exit 0, 19 seconds). Two additional executions of the same command with `--rerun-tasks` also passed (16 and 15 seconds), not UP-TO-DATE test reuse. This is three consecutive passing runs (observed pass^3 stability); pass@1 and pass@3 are both 100% for this fixed 16-test regression suite, not a statistical estimate of independent agent implementation success.

## Guarantees

| Guarantee | Test | Type | Result |
| --- | --- | --- | --- |
| Inflected two-word phrases match symmetrically across all six topics; exact mode does not stem | RussianMorphologyTest.inflectedPhrasesMatchSymmetricallyForAllSixTopics | Core integration | PASS |
| шифрование and шифрования match; unrelated whole words do not | RussianMorphologyTest.encryptionRegressionAndUnrelatedWholeWords | Core integration | PASS |
| Overlapping matches deduplicate coverage and never cross .!? | RussianMorphologyTest.stemmingPreservesSentenceBarriersAndUniqueCoverage | Core integration | PASS |
| Unicode, decomposed ё, Latin/CJK, empty inputs and invalid expressions remain stable | RussianMorphologyTest.unicodeExactModeAndEmptyTextRemainStable | Core integration | PASS |
| Cancellation preserves the thread interruption flag | RussianMorphologyTest.cancellationInStemmingModePreservesInterrupt | Core integration | PASS |
| 36 concurrent runs across six topics are isolated; 10,001-word input counts correctly | RussianMorphologyTest.concurrentStemmingAndExactRunsDoNotShareMutableState | Core integration | PASS |
| Existing exact-mode/scoring behavior remains unchanged | TextAnalyzerTest (10 tests) | Core integration | PASS |

JaCoCo report produced by these runs: `TextNormalization` has 134/134 instructions, 16/16 branches, 33/33 lines, and 5/5 methods covered (100%). Whole-application coverage and GUI/full-suite checks are deferred to the parent session; this scoped run does not claim their coverage.

## Packaging notice regression

Before modifying packaging, `--no-daemon jar distZip` succeeded but ZIP inspection found `NOTICE_COUNT=0` in both artifacts (behavioral RED). After adding notice sources to all Jar tasks and the main distribution, `--no-daemon jar shadowJar distZip` succeeded. ZIP inspection found exactly one `THIRD-PARTY-NOTICES.md` in each regular JAR, shaded JAR and distribution ZIP; each bundled file matched the source text exactly. Existing notices were not excluded or overwritten by this change.

## Design limits and handoff

A mutable Snowball instance is allocated once per stemming-enabled tokenize call, not once per word or globally. Exact mode allocates none. This is suffix-based Russian stemming, not dictionary lemmatization or semantic matching; stem collisions and irregular forms remain possible. No dictionary entries or GUI code were changed here. The parent's separate vocabulary test was intentionally excluded while its dictionary work was pending. No commits were created; parent review and full-suite validation remain required.
