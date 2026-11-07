# OpenRune Control

Build the cache and server, run the server, and open the dev tools from one window. Launch
`OpenRune Control Panel.bat`. All it needs is JDK 21 or newer: `ControlPanel.java` runs straight from
source, with no build step and no dependencies.

- `ControlPanel.java`: the backend, on 127.0.0.1:8095. `catalog()` lists every job, and the page can
  only ask for one of those by id. To add a job, add an `Action` there; it shows up in the panel.
- `web/`: the page. `editor.js` is the code editor, `files.js` the Files view around it.
- The Files view can read and change anything in the repo, and nothing outside it. Git's own files
  are read-only, and deleting goes to the Recycle Bin.
- `panel.properties`: optional settings for this machine. See `panel.properties.example`.
- Closing the window leaves the game server running. The panel exits about 30 seconds later, unless a
  job is still running, in which case it waits for the job to finish.

## The OpenRune UI

`web/openrune-ui.css` is the shared look for all OpenRune tools. Link it and use its tokens (`--or-*`)
and classes (`.or-btn`, `.or-dot`, `.or-tag`, `.or-eyebrow`, `.or-cut`):

- Ember means "the thing to press" or "working now". Nothing else is ember.
- Rune teal means "healthy". Red means "failed or dangerous".
- Corners are chamfered, not rounded.
- Eyebrow labels are uppercase mono. Everything else is sentence case.

`legacy/` holds the old Windows Forms panel.
