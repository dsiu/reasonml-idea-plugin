---
name: install-plugin
description: Build a fresh distribution of reasonml-idea-plugin and install it into a local IntelliJ IDEA installation on macOS. Use when asked to build and install the plugin into IntelliJ IDEA or IntelliJ IDEA EAP.
---

# Install plugin into IntelliJ IDEA

Run the bundled installer script from the repository root:

```bash
.agents/skills/install-plugin/scripts/install.sh [APP_PATH] [--no-clean]
```

- `APP_PATH` defaults to `/Applications/IntelliJ IDEA EAP.app` (falls back to `~/Applications/IntelliJ IDEA.app`).
- Default mode runs `./gradlew clean buildPlugin`. Pass `--no-clean` for an incremental `./gradlew buildPlugin`.

The script:

1. Resolves `JAVA_HOME` from the target app's bundled JBR (`Contents/jbr/Contents/Home`) so Gradle runs on an ARM64 JDK.
2. Reads `dataDirectoryName` and `buildNumber` from `Contents/Resources/product-info.json` to locate `~/Library/Application Support/JetBrains/<dataDirectoryName>/plugins`.
3. Builds the plugin zip under `build/distributions/`.
4. Replaces `reasonml-idea-plugin/` in the IDE's plugins directory with the fresh zip contents.
5. Verifies the installed main JAR SHA-256 matches the zip entry, checks `disabled_plugins.txt`, and reports whether IntelliJ IDEA needs a restart.
