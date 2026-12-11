# Build and release

The check workflow runs on pull requests, the main branch, and version tags. A tag push runs this
repository’s release job after the checks pass.

Use JDK 25 for the source build and Javadoc and JDK 17 for the distribution smoke tests.
Use Temurin 25 for the published Javadoc.

Pin each sibling in [build-inputs.json](../../build-inputs.json) to its reviewed Git commit and commit
those pins before computing the tag. Keep the pins on `main` and advance them in reviewed changes.
The release job records the resolved commits with its artifacts.

## Compute the release tag

Run this from the clean checkout of the release commit on the main line. Use a distinct build
ID for each release attempt. The workflow extracts the same build ID from the resulting tag.

```sh
version=$(
  TWOPI_BUILD_AUTHORITY=official TWOPI_BUILD_TRIGGER=on-demand TWOPI_SOURCE_BRANCH=main \
  TWOPI_BUILD_ID="$(date -u +%y%m%d%H%M)" \
    ./gradlew --no-configuration-cache -q properties | sed -n 's/^version: //p'
)
test -n "$version" && printf 'v%s\n' "$version"
```

Create the reported tag at the same commit. The workflow verifies the checkout, branch ancestry
and version before it stages any release files.

## Rehearse or publish

A tag stages an inspectable workflow artifact. The default rehearsal uses a disposable signing key
for Maven Central bundles. Set the repository variable `RELEASE_PUBLISH` to `true` for authorized
production tag runs. Set it to `validate` on a separate tag to exercise the publishing services
without making the artifacts public. The validation uses the configured credentials for the
destinations named below. Rehearsal and validation runs each leave their own tag.

Run **Checks** from GitHub Actions with **Build development distribution candidates** selected to
qualify platform packages from a branch. Download the `distributions-*` artifacts from the run.
The standard public runners build Linux x86-64 and ARM64, macOS Intel and Apple Silicon, and
Windows x86-64. The native CLI runs its GraalVM checks on each runner. The viewer uses a bundled
Java runtime and the JavaFX modules for that runner's OS and architecture. The Intel Mac CLI uses
Liberica Native Image Kit. [GitHub-hosted runners](https://docs.github.com/en/actions/reference/runners/github-hosted-runners)

On a tag, the release job verifies the complete platform asset set before publishing. Its workflow
artifact includes `build/maven-staging/`, `build/central-bundle.zip`, the resolved source inputs,
and `build/release-downloads/`. Rehearsals also include the disposable signer’s public key. The
download directory contains the [installable packages](../users/distributions.md), Homebrew casks,
and `SHA256SUMS`.

With `RELEASE_PUBLISH` set to `true`,
the release job publishes the API, runtime and six provider libraries to Maven Central. It then attaches
the CLI and viewer downloads to a GitHub release.
Set `SIGNING_KEY` and `SIGNING_PASSWORD` for the signing step and
`SONATYPE_MAVEN_CENTRAL_USERNAME_PASSWORD_BASE64` for the upload step. A PGP checksum
mismatch during signing can indicate a missing or incorrect passphrase.
[Maven Central publishing requirements](https://central.sonatype.org/publish/requirements/)

A validation run also leaves a draft GitHub release. You can delete the draft after inspecting it.
The release job generates notes from the tag history. Describe user-visible changes in commits
or pull requests.

The staging log reports the number of libraries and files, plus the bundle size before and after
ZIP compression. Review monthly file count, release size and release count in the Central Portal’s
**Usage Center**. Sonatype groups usage across the namespaces assigned to the same organization.
[Maven Central publishing limits](https://central.sonatype.org/publish/maven-central-publishing-limits/)

[Release helper and recovery steps][release-helper]

## Build the expanded Javadoc

Run `./gradlew privateSurfaceJavadoc` and open `build/docs/private-surface-javadoc/index.html`
in the module you want to inspect. The `check` task generates these pages locally. The
release publishes a single Javadoc archive per library, covering its public API.

## Source notices

For this release, use the project authors and the year in [NOTICE](../../NOTICE)
in new SPDX headers for project source. Keep dates already attached to existing
work. Review the first-publication year when publishing new work, and preserve
a file's attribution when moving or renaming it. Keep upstream notices and
licenses with the code they apply to.

[REUSE.toml](../../REUSE.toml) applies repository-level metadata to files whose bytes need to stay
exact, such as formatter fixtures, and files without a suitable comment syntax.
Use the REUSE tool to annotate new source and check a clean source checkout.

```sh
reuse annotate --single-line --year 2026 --copyright "The DiagLog Authors" \
    --license Apache-2.0 path/to/new-file.java
reuse lint
```

[release-helper]: https://github.com/2pi-expressions/gradle-build-identity/blob/main/.github/release.md
