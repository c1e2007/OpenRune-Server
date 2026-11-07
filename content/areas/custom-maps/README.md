# Custom maps

Map squares edited in the OSRS Map Editor (`C:\Users\cjeas\Desktop\OSRS-Map-Editor`, BSD-2, built
from source with save support for the rev 230+ map layout added). Each edited square is stored in
`pack/src/main/resources/pack/maps/<x>_<z>/` as the raw map files (`0.dat` terrain, `1.dat` objects)
and written over the cache's copy on every cache build, so edits survive OSRS updates.

## Workflow

1. **Open OpenRune map.bat** (in the editor folder) - opens the editor on `.data/map-editor/cache`,
   a working copy of the client cache. Make it with `syncMapEditor` first if it's missing (the
   launcher does this for you).
2. Edit and press **Ctrl+S**. Don't use the editor's "Save to server" button (it's for another
   server project).
3. **Send edits to server.bat** - runs `exportMaps` (copies every square that differs from the
   client cache into this pack) and rebuilds the cache. Restart the server.

After an OSRS update (fresh cache download + build), run
`gradlew :content:areas:custom-maps:custom-maps-pack:syncMapEditor` so the editor starts from the new
cache with your squares already applied.

## Removing a square

Delete its folder here, then download a fresh cache (`gradlew :or-cache:freshCache`) and run
`syncMapEditor`. The pack only overwrites squares; it never restores the originals by itself.

## Notes

- Brand-new squares (Add Region in the editor) are exported as new map squares.
- NPC and item spawns still go in `.data/raw-cache/map/npcs` and `objs` (TOML), not the editor.
