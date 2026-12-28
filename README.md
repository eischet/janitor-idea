# janitor-idea


<!--
![Build](https://github.com/eischet/janitor-idea/workflows/Build/badge.svg)
[![Version](https://img.shields.io/jetbrains/plugin/v/MARKETPLACE_ID.svg)](https://plugins.jetbrains.com/plugin/MARKETPLACE_ID)
[![Downloads](https://img.shields.io/jetbrains/plugin/d/MARKETPLACE_ID.svg)](https://plugins.jetbrains.com/plugin/MARKETPLACE_ID)

## Template ToDo list
- [x] Create a new [IntelliJ Platform Plugin Template][template] project.
- [ ] Get familiar with the [template documentation][template].
- [ ] Adjust the [pluginGroup](./gradle.properties) and [pluginName](./gradle.properties), as well as the [id](./src/main/resources/META-INF/plugin.xml) and [sources package](./src/main/kotlin).
- [ ] Adjust the plugin description in `README` (see [Tips][docs:plugin-description])
- [ ] Review the [Legal Agreements](https://plugins.jetbrains.com/docs/marketplace/legal-agreements.html?from=IJPluginTemplate).
- [ ] [Publish a plugin manually](https://plugins.jetbrains.com/docs/intellij/publishing-plugin.html?from=IJPluginTemplate) for the first time.
- [ ] Set the `MARKETPLACE_ID` in the above README badges. You can obtain it once the plugin is published to JetBrains Marketplace.
- [ ] Set the [Plugin Signing](https://plugins.jetbrains.com/docs/intellij/plugin-signing.html?from=IJPluginTemplate) related [secrets](https://github.com/JetBrains/intellij-platform-plugin-template#environment-variables).
- [ ] Set the [Deployment Token](https://plugins.jetbrains.com/docs/marketplace/plugin-upload.html?from=IJPluginTemplate).
- [ ] Click the <kbd>Watch</kbd> button on the top of the [IntelliJ Platform Plugin Template][template] to be notified about releases containing new features and fixes.
- [ ] Configure the [CODECOV_TOKEN](https://docs.codecov.com/docs/quick-start) secret for automated test coverage reports on PRs
-->

<!-- Plugin description -->
An IntelliJ IDEA plugin for the Janitor scripting language ( https://github.com/eischet/janitor ):
syntax highlighting, errors from Janitor's own compiler, code completion, documentation of built-in functions and
members, a run configuration with a debugger, and a REPL.
<!-- Plugin description end -->

Errors and completion come from Janitor itself (`RunnableScript.getDiagnostics()` and `JanitorCompletions`), so they follow
the Janitor version in `gradle.properties`. The REPL and the `ide` global offer the same modules as the standalone REPL.

## Running and debugging

The icon next to the first line and the context menu run or debug a script. It runs inside the IDE, on a thread of its own, so
the `ide` global works there, too. Changes are saved first, as the script and its imports are read from disk.

- Expressions are evaluated where the script is paused; in the functions that called it, only the variables are shown.
- If several scripts pause at once (e.g. callbacks on other threads), the debugger shows one after the other.

## Building with a Janitor prerelease

The default build uses the Janitor version and repository from `gradle.properties`.
For an internal prerelease, override both properties without changing tracked files:

```text
gradlew.bat build -PjanitorVersion=0.9.62 -PjanitorRepositoryUrl=https://your-internal-repository/releases
```

The repository can use the usual Maven/Gradle credentials configuration. A normal
`gradlew.bat build` continues to use the configured official version.

Janitor versions installed locally with `mvn install` take precedence, so the build also works where the
repository is out of reach.

## Updates from your own server

IDEs can install the plugin and its updates from any web server. Set the directory for it in `~/.gradle/gradle.properties`,
as a web address and as a local or network path (with slashes, because a backslash is an escape character there):

```properties
pluginDownloadUrl=https://your-server/idea-plugins
pluginUploadDirectory=//your-server/web/idea-plugins
```

This builds the ZIP and an `updatePlugins.xml` for it in `build/distributions` and copies both to the server:

```text
gradlew.bat updatePluginsXml
```

The directory must exist. Without `pluginUploadDirectory` nothing is copied; then copy the ZIP first and `updatePlugins.xml` last.

Add the address of `updatePlugins.xml` in the IDE under <kbd>Settings</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> >
<kbd>Manage Plugin Repositories</kbd>. IDEs only offer an update if `pluginVersion` is higher than the installed version.

<!--
## Installation

- Using the IDE built-in plugin system:

  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>Marketplace</kbd> > <kbd>Search for "janitor-idea"</kbd> >
  <kbd>Install</kbd>

- Using JetBrains Marketplace:

  Go to [JetBrains Marketplace](https://plugins.jetbrains.com/plugin/MARKETPLACE_ID) and install it by clicking the <kbd>Install to ...</kbd> button in case your IDE is running.

  You can also download the [latest release](https://plugins.jetbrains.com/plugin/MARKETPLACE_ID/versions) from JetBrains Marketplace and install it manually using
  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> > <kbd>Install plugin from disk...</kbd>

- Manually:

  Download the [latest release](https://github.com/eischet/janitor-idea/releases/latest) and install it manually using
  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> > <kbd>Install plugin from disk...</kbd>
-->

---
Plugin based on the [IntelliJ Platform Plugin Template][template].

[template]: https://github.com/JetBrains/intellij-platform-plugin-template
[docs:plugin-description]: https://plugins.jetbrains.com/docs/intellij/plugin-user-experience.html#plugin-description-and-presentation
