# Security pipeline

[`.github/workflows/security.yml`](../../.github/workflows/security.yml) runs three gates on every push to `main` and
every pull request.

| Job | Tool | Fails when |
| :--- | :--- | :--- |
| `secrets` | gitleaks 8.30.1 | a secret is found anywhere in the git history |
| `dependencies` | osv-scanner 2.8.1 | a locked dependency version has a known vulnerability |
| `mobsf` | MobSF 4.7.1, static scan of the release APK | the scan reports a high-severity finding that `docs/security/mobsf-baseline.json` does not list |

## What has been run

| Check | Where | Result |
| :--- | :--- | :--- |
| gitleaks on this repository | locally, same version | no leaks |
| gitleaks on a throwaway clone with a planted GitHub-style token | locally | exit code 1, one leak |
| osv-scanner on `app/gradle.lockfile` before the fix | locally, same version | exit code 1: GHSA-xxph-c9ww-hj94 in Guava 33.5.0, a dependency of LiteRT 2.5.0 |
| osv-scanner after forcing Guava 33.7.2 | locally | no issues |
| `mobsf_gate.py` | locally, on reports written by hand in MobSF's format | passes, fails on a new finding, reports a fixed one |
| The workflow itself, MobSF included | GitHub Actions | not run yet |

The MobSF job has no baseline yet. Until one is committed it prints the high-severity findings, uploads them as a
candidate baseline in the `mobsf-report` artifact, and passes with a warning. Review that file and commit it as
`docs/security/mobsf-baseline.json`; from then on a new high-severity finding fails the job.

Not done: a pull request that demonstrates each gate failing in CI.

## Using it in another Android repository

1. Copy `.github/workflows/security.yml` and `tooling/security/mobsf_gate.py`.
2. Lock the dependency versions that ship, so there is something for osv-scanner to read. In the app module's
   `build.gradle.kts`:

   ```kotlin
   configurations.matching { it.name == "releaseRuntimeClasspath" }.configureEach {
       resolutionStrategy.activateDependencyLocking()
   }
   ```

   Then run `./gradlew :app:dependencies --configuration releaseRuntimeClasspath --write-locks` and commit
   `app/gradle.lockfile`. Run it again after every dependency change.
3. In the `mobsf` job, change the Gradle task and the APK path if your module is not `:app`, and drop the NDK step if
   you have no native code.
4. Push. Take `mobsf-report.json.baseline-candidate.json` from the first run's artifact, review each finding, and
   commit it as `docs/security/mobsf-baseline.json`.
5. To accept a vulnerability you cannot fix yet, add an `osv-scanner.toml` next to the lockfile with the ID, a reason
   and an expiry date. To accept a gitleaks finding, add its fingerprint to `.gitleaksignore`.

Badge:

```markdown
[![Security](https://github.com/<owner>/<repo>/actions/workflows/security.yml/badge.svg)](https://github.com/<owner>/<repo>/actions/workflows/security.yml)
```
