<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# janitor-idea Changelog

## [Unreleased]

## [0.0.12]
### Changed
- The release version of Janitor 0.9.84 instead of a preview

## [0.0.11]
### Changed
- Janitor 0.9.84
- The plugin no longer contains the JetBrains annotations, the IDE brings its own

## [0.0.10]
### Changed
- `janitor.host` is `idea` instead of `unknown` for scripts that run in the IDE

### Fixed
- The heart in the icon of the REPL is visible while the REPL is active

## [0.0.9]
### Fixed
- The heart in the icons is no longer cut off at the lower right in IntelliJ 2026.3

## [0.0.8]
### Added
- Run configuration "Janitor Script", also from the context menu of a script
- Debugger: breakpoints with conditions and log expressions, stepping, run to cursor, pause, call stack, variables, evaluate and watches, and optionally a pause on errors
- `for` loops with `else`
- The modules `excel`, `word`, `hue` and `enet`
- `import "./foo" as foo;` loads `foo.janitor` next to the script, or from the project directory in the REPL; other names are searched in `JANITOR_PATH` and `~/.janitor/modules`
- Completion after `import`, for the members of imported modules, and for the files and editors of the `ide` global
- Doc comments (`/** ... */`) have a color of their own and are shown in completion and quick documentation
- HELP texts for files and editors of the `ide` global

### Changed
- Janitor 0.9.83
- The icon next to the first line runs or debugs the script with the run configuration; "Run in Janitor REPL" is in the context menu

## [0.0.7]
### Added
- Code completion from Janitor's `JanitorCompletions`: keywords, globals (also from `*.d.jan` manifests), the script's own names and members
- Quick documentation for global functions and members from their HELP texts
- HELP texts for the members of the `ide` global
- The REPL offers the modules of the standalone REPL (`import files;` and so on)

### Changed
- Janitor 0.9.72
- Errors are marked with the messages and positions of Janitor's compiler, including compiler errors like invalid literals
- A hash-bang line, `as` and `~=` are highlighted; `import foo;` declares `foo`
- REPL: `print` no longer writes a trailing space
