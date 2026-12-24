# Manage branches and cut a release

This fork follows the branching and release model from `giraud/reasonml-idea-plugin`. Each supported IntelliJ Platform line has one long-lived branch, and releases cascade upward from `master`.

## Branch layout

Use the following branch conventions in this repository.

- `master` targets the oldest supported IntelliJ Platform version.
- Each supported IDE line has a branch named `<build>-<year.minor>`, such as `243-2024.3`, `251-2025.1`, and `252-2025.2`.
- Feature branches use `github/<issue-number>`, such as `github/495`.
- Older active IDE branches pin `pluginUntilBuild` to their build line in `gradle.properties`, such as `251.*`.
- The newest IDE branch comments out `pluginUntilBuild` in `gradle.properties` and `untilBuild` in `build.gradle`. That keeps the newest build compatible with upcoming IDE versions until you cut the next IDE branch.
- `build.gradle` sets `version = pluginVersion + '-' + platformVersion`. A single plugin release produces separate versioned artifacts such as `0.131-2024.3`, `0.131-2025.1`, and `0.131-2025.2`.

## Prepare a release on master

Cut every release on `master` before you update the IDE branches.

1. Merge all bug fixes and features into `master`.
2. Update `pluginVersion` in `gradle.properties` to the next version number, such as `0.132`.
3. Add a dated release heading and bullet items to `CHANGELOG.md`.
4. Replace the `<ul>` items inside `patchPluginXml.changeNotes` in `build.gradle` so they match the release.
5. Run `./gradlew test` with JDK 21 to verify the build on `master`.
6. Commit the changes with a message such as `Prepare for release 0.132`.

## Propagate the release across IDE branches

Merge the release upward one IDE branch at a time.

1. Check out the oldest active IDE branch after `master`.
2. Merge the preceding branch into the current branch. For example, merge `master` into `243-2024.3`, then merge `243-2024.3` into `251-2025.1`, and then merge `251-2025.1` into `252-2025.2`.
3. When resolving merge conflicts in `gradle.properties`, keep the current branch's `platformVersion`, `pluginSinceBuild`, `pluginUntilBuild`, `platformPlugins`, and `platformBundledPlugins`.
4. Fix any IntelliJ Platform API deprecations or breaking changes for that IDE version.
5. Run `./gradlew test` with JDK 21 on the branch.
6. Repeat steps 2 through 5 until you reach the newest IDE branch.

## Build and publish plugin artifacts

This repository does not configure automated publishing in `build.gradle` or `.github/workflows/`. Releases do not use GitHub Releases or Git tags.

1. Check out an active IDE branch.
2. Run `./gradlew buildPlugin` with JDK 21.
3. Locate the generated plugin zip in `build/distributions/`.
4. Repeat steps 1 through 3 for every active IDE branch.
5. Upload each zip to JetBrains Marketplace manually.

## Add a new IntelliJ Platform branch

Cut a new IDE branch from the current newest IDE branch when a new IntelliJ Platform version ships.

1. On the previous newest branch, uncomment `pluginUntilBuild` in `gradle.properties` and `untilBuild` in `build.gradle` to pin its upper bound.
2. Create the new branch from that branch and name it `<build>-<year.minor>`, such as `253-2025.3`.
3. Update `pluginSinceBuild`, `platformVersion`, `platformPlugins`, and `platformBundledPlugins` in `gradle.properties`.
4. Comment out `pluginUntilBuild` in `gradle.properties` and `untilBuild` in `build.gradle` on the new branch.
5. Fix any API changes required by the new platform version.
6. Run `./gradlew test` with JDK 21 to verify the new branch.

## Retire an older IntelliJ Platform branch

Drop support for an older IDE version by moving the floor forward.

1. Stop merging new releases into the retired branch. Leave the branch in the repository as history.
2. Add a note under `# unreleased` in `CHANGELOG.md` on `master` that states the new minimum supported IDE version.
3. Update `gradle.properties` on `master` to target the new minimum IDE version before the next release.
