# Debugger: possible next steps

- Script arguments in the run configuration. `janitor.args` is a static field, so two runs at once would share it; needs a
  change in Janitor.
- Inline values in the editor, changing variables.
- Debugging scripts that run in another application. Needs a protocol between IDE and host, which Janitor does not have (large).
