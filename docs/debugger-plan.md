# Debugging Janitor scripts in the IDE

Goal: click a breakpoint into the gutter of a `.janitor` file, press Debug, and use the IDE's own debugger window: call
stack, variables, stepping, evaluate. Janitor 0.9.83 has everything needed for the script side (`DebugSession`,
`PausedScript`); the plugin only connects it to the platform's XDebugger API.

Scripts run inside the IDE, on a thread of their own, as they do in the REPL. So `ide` works while debugging, and no protocol
is needed.

## Step 1: run configuration (medium)

- "Janitor Script" with the script file as its only setting; created from the file by the context menu and the gutter icon.
- Compiles the saved file with its path as origin, so relative imports work; output goes to a console of the Run window.
- Stop ends the script: `process.setCancellation(token)`.
- Useful without the debugger, and Debug needs it, as the platform only debugs run configurations.

## Step 2: debugger (medium)

| Platform | Janitor |
|---|---|
| `XLineBreakpointType.canPutAt` | `checkCompile(...).getStatementLines()`, kept until the text changes |
| breakpoints, also changed during the run | `session.setBreakpoints(module, lines)` with their conditions |
| `XDebugProcess`: resume, step into/over/out, pause | the methods of the same names |
| stop | cancel the run, then `session.close()` |
| `XSuspendContext`, one execution stack per paused script | `PausedScript.getStack()` |
| variables, grouped by local, closure, module, global | `getVariables(frame)`, children by `getContents(value)` |
| evaluate and watches | `evaluate(text)`; editor with highlighting and completion |
| "Pause on errors" switch, off by default | `session.setPauseOnErrors(...)`, error text shown in the frame |

- All calls into a paused script wait for its thread, so none may run on the UI thread. A script that is in an `ide` call waits
  for the UI thread itself; the two would block each other.
- Expressions only see the variables of the top frame, because `evaluate` has no frame argument. In other frames, evaluate is off.
- Several scripts can pause at once (callbacks on other threads). The first one is shown, the others wait their turn.

Tests: run a script with the real `DebugSession` through our `XDebugProcess`: breakpoint in the script and in an imported file,
condition, step over, variables of a function, stop during an endless loop, stop while paused.

## Step 3: later, if wanted

- Script arguments. `janitor.args` is a static field, so two runs at once would share it; needs a change in Janitor.
- Inline values in the editor, changing variables.
- Debugging scripts that run in another application. Needs a protocol between IDE and host, which Janitor does not have (large).

## Open questions

1. Breakpoints belong to a module *name*, and imported files are named without their directory: `a/util.janitor` and
   `b/util.janitor` share their breakpoints. Proposal: a small addition to `DebugSession` that also matches the origin (the file
   path), while 0.9.83 is still open. Without it, this stays a known limitation.
2. The gutter icon runs scripts in the REPL today, which keeps their variables for further input. Proposal: the icon uses the
   new run configuration, and "Run in REPL" stays in the context menu.
