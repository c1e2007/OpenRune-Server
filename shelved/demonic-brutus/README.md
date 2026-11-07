# Demonic Brutus (shelved)

Paused on 2026-10-28 to work on the Grand Exchange. Everything needed to bring it back:

- `brutus.patch`: the fight (Brutus.kt: `demonicSpec`, ghosts, phase two projectiles, 45-56
  specials), the potato entry and the return-home exit (BrutusInstance.kt), and the
  `varn.brutus_ghost_side` gameval + varn definition. Apply with `git apply shelved/demonic-brutus/brutus.patch`.
- `PotatoTable.kt.txt`: spawns the Abyssal potato on the plaza table. Restore to
  `content/areas/home-city/src/main/kotlin/org/rsmod/content/areas/homecity/PotatoTable.kt`.
- `demonic_brutus_npc.toml`: Demonic Brutus' stats (1237 hp = 750 + 487). Append to
  `content/areas/home-city/pack/src/main/resources/pack/configs/home_city_npcs.toml`.
- The red table (loc 11892) at grid (191, 219) in CityDesigner's plaza(): re-add
  `place(POTATO_TABLE, 0, 191, 219);`.

The server crashed on boot last time because the varn definition was missing; the patch includes it now.
