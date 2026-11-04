<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# janitor-idea Changelog

## [Unreleased]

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
