# Goodcover Fork Maintenance Guide

This fork (`goodcover/bleep`) keeps Goodcover's pending changes cleanly separated so each can be opened as an independent upstream PR against `oyvindberg/bleep` and dropped once merged.

## Branch Layout

- `master` — fast-forward mirror of `upstream/master` (`oyvindberg/bleep`). Never commit directly here.
- `pr/portable-system-jdk-digest` — hashes a platform-independent `<javaHome>/release` fingerprint into `Digests`/`DigestsAt` and `SetupBleepBsp` daemon keys when `jvm: { name: system }` is used.
- `pr/portable-zinc-cache` — canonicalizes Zinc classpath order by virtual ID, normalizes Coursier jar IDs across Maven mirrors (`${LIB}/maven/...`), and relativizes multi-path/`=`-delimited compiler options.
- `pr/shared-sbt-test-concurrency` — adds `testFork: per-project-concurrent` so thread-safe sbt-interface test suites (MUnit, ZIO Test) can run concurrently in one shared JVM up to `maxConcurrentSuites`.
- `pr/digests-at-gitignore` — makes `Digests.hashDirectoriesAt` respect `.gitignore` via `gitLsFilesUnder` (matching `Digests.hashFilesystem`) so gitignored-only directories (like `.bleep/gc-bleep/codegen`) don't block `--unsafe-seed-ref` for downstream sourcegen consumers.
- `pr/sourcegen-cache-state` — records `SourcegenState` under `SourcegenLock` when `RemoteCache.Pull` restores cached sourcegen outputs (and gates `RemoteCache.Push` on `SourcegenState.Fresh`, including verified empty-output declarations) so subsequent compiles skip re-running cached generators.
- `pr/targz-compressed-entry-size` — streams `TarGz.unpack` entries in fixed-size chunks instead of rejecting uncompressed `size > archive.length` (fixes #743 regression on compressible files like Zinc analysis or generated sources while still preventing huge upfront allocations on corrupt headers).
- `goodcover` — integration branch merging the active `pr/*` branches on top of `master`, plus one fork-only packaging commit (`.github/workflows/goodcover-release.yml`, `flake.nix`, `nix/`, and this file).

## Syncing with Upstream

```bash
git fetch upstream
git checkout master && git reset --hard upstream/master
git push origin master

# Rebase each still-open PR branch onto upstream/master
for b in pr/portable-system-jdk-digest pr/portable-zinc-cache pr/shared-sbt-test-concurrency pr/digests-at-gitignore pr/sourcegen-cache-state pr/targz-compressed-entry-size; do
  git checkout "$b" && git rebase master && git push --force-with-lease origin "$b"
done

# Merge master into goodcover (never force-push goodcover, so historical flake.lock commits remain reachable)
git checkout goodcover
git merge master
```

Delete any `pr/*` branch once its upstream PR lands in `oyvindberg/bleep`.

## Cutting a Goodcover Release (`v1.0.0-M16-gc.N`)

Required GitHub Actions secrets in `goodcover/bleep`:
- `GC_MAVEN_USERNAME` — Reposilite publish username
- `GC_MAVEN_PASSWORD` — Reposilite publish password
- Optional repository variable `GC_MAVEN_REPO_URL` (defaults to `https://repos.gc4.infra.goodcover.com/private`)

Steps:
1. Push `goodcover`, then tag and push:
   ```bash
   git checkout goodcover
   git tag v1.0.0-M16-gc.1
   git push origin goodcover v1.0.0-M16-gc.1
   ```
2. Wait for the `Goodcover Release` GitHub Actions workflow to finish:
   - Builds and smoke-tests native binaries for Linux (`x86_64`, `aarch64`) and macOS (`aarch64`)
   - Publishes all `build.bleep` jars (`bleep-bsp`, `bleep-test-runner`, `bleepscript`, `bleep-core`, `bleep-model`, `bleep-cli`, …) to Goodcover Reposilite at `1.0.0-M16-gc.1`
   - Uploads `bleep-*.tar.gz` and `SHA256SUMS` to GitHub Release `v1.0.0-M16-gc.1`
3. Update `nix/release.json` with the release's SRI hashes:
   ```bash
   ./nix/update-release.sh 1.0.0-M16-gc.1
   git add nix/release.json && git commit -m "Update nix/release.json for v1.0.0-M16-gc.1" && git push origin goodcover
   ```
4. In `core` (or other repos):
   - Add `bleep-fork.url = "github:goodcover/bleep?ref=goodcover";` to `flake.nix` and pass `bleep = bleep-fork.packages.${system}.default;` to `mkBleepWrapper`
   - Set `$version: 1.0.0-M16-gc.1` and `build.bleep:bleepscript:1.0.0-M16-gc.1` in `bleep.yaml`
   - Switch projects that want concurrent shared-JVM MUnit/ZIO Test suites to `testFork: per-project-concurrent`
