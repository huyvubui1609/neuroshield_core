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
| The whole workflow | GitHub Actions, first run on commit `0659c47` | all three jobs passed: gitleaks scanned 33 commits, osv-scanner 123 packages, and MobSF reported one high-severity finding |

That one MobSF finding is `cert:Missing Code Signing certificate`: the scanned APK is the unsigned release build,
because the repository holds no release keystore. It is the only entry in
[`mobsf-baseline.json`](mobsf-baseline.json). Any other high-severity finding fails the job.

When a repository has no baseline file, the job prints the high-severity findings, uploads them as a candidate
baseline in the `mobsf-report` artifact, and passes with a warning. That is how the baseline above was made.

## The gates failing in CI

Two throwaway pull requests, closed without merging:

| Pull request | Change | Result |
| :--- | :--- | :--- |
| [#1](https://github.com/huyvubui1609/neuroshield_core/pull/1) | Removes the Guava constraint, so the lockfile has Guava 33.5.0 again | `dependencies` failed: osv-scanner reported GHSA-xxph-c9ww-hj94. The other four jobs passed. |
| [#2](https://github.com/huyvubui1609/neuroshield_core/pull/2) | Adds a Kotlin file with a hardcoded API key (random text, never a credential) | `secrets` failed: gitleaks reported one leak. The other four jobs passed. |

The MobSF gate has not been shown failing in CI. Its comparison logic was exercised locally on hand-written reports.

One false positive so far: graphify's cache maps file paths to content hashes, and `gemini-api.md` next to its
SHA-256 matched the generic API key rule. [`.gitleaks.toml`](../../.gitleaks.toml) keeps the default rules and
allowlists `graphify-out/cache/` only; a planted key elsewhere still fails the scan.

gitleaks scans every branch it can see, so a branch with a planted secret fails the `secrets` job of other branches
until it is deleted. Both demo branches were deleted after the pull requests were closed.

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
