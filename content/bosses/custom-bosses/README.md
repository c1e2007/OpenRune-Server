# Custom bosses (boss creator)

Make your own boss with one file. Each boss is a TOML file in
`src/main/resources/custom-bosses/`. The file name is the boss id (`ashen_warden.toml` makes
`::boss ashen_warden`). `ashen_warden.toml` is a full example with a comment on every field.

## Making a boss

1. Copy `ashen_warden.toml` to `my_boss.toml` and edit it.
2. Double-click **Create bosses.bat**. It turns every boss file into a real NPC (look, stats,
   drops, spawn) and rebuilds the cache (about 2 minutes).
3. Restart the server. In game, `::boss my_boss` spawns it 3 tiles east of you. `::bosses` lists
   all of them.

If you only change attacks or phases, a server restart is enough. The look, stats, drops and
spawn need **Create bosses.bat** first.

## What you can set

| Section | Fields |
|---|---|
| top | `name`, `examine`, `looks_like` (an existing npc to copy the model and animations from), `scale` (%), `size` (tiles), `models` (replace the model parts), `recolour` (`[from, to]` pairs), `combat_level`, `spawn = [x, z, level]` |
| `[stats]` | `hitpoints`, `attack`, `strength`, `defence`, `magic`, `ranged`, `attack_rate` (ticks), `respawn_ticks`, `aggressive`, `aggro_range`, `attack_range`, `max_range` |
| `[bonuses]` | `stab`, `slash`, `crush`, `magic`, `ranged` (defence), `attack_melee`, `attack_magic`, `attack_ranged` |
| `[anims]` | `death`, `defend` |
| `[[attacks]]` | `name`, `style` (melee/ranged/magic/typeless/dragonfire), `min_hit`, `max_hit`, `weight`, `cooldown`, `anim`, `cast_spotanim`, `projectile` + `travel` + `impact`, `say`, `poison`, `freeze`, `drain_prayer_percent`, `heal`, `aoe = { telegraph, impact, count = [min, max], windup, radius }`, `summon = { npc, count, radius, duration }` |
| `[[phases]]` | `name`, `at_hp_percent`, `attack_rate`, `say`, `heal`, `attacks` (names of the attacks used in this phase) |
| `[drops]` | `always`, `total`, `main` (`item`, `count` or `[min, max]`, `weight`, or `nothing = true`), `rare` (`item`, `count`, `one_in`) |

Melee attacks are only picked when the boss is next to its target.

## Finding names

- **NPCs, models:** `osrs-dumps/dump.npc` lists every npc (`[godwars_zamorak_avatar]` is
  `npc.godwars_zamorak_avatar`) with its `model1=`, `model2=` model ids.
- **Animations, spotanims, projectiles:** the existing bosses in `content/bosses/*` use plenty
  (`seq.*`, `spotanim.*`, `projanim.*`). Animations must belong to the same skeleton as the model,
  or the boss will twist. Using anims from the same npc you copy in `looks_like` is the safe route.
- **Colours:** `List model colours.bat 27683 27681` prints each model's colours with their hue,
  saturation and lightness. A colour is `hue * 1024 + saturation * 128 + lightness` (hue 0-63,
  saturation 0-7, lightness 0-127).

## What gets generated

`createBosses` writes these files. Don't edit them by hand; they are rewritten each run.

- `pack/src/main/resources/gamevals.toml`: npc ids (65400-65499, kept stable once given)
- `pack/src/main/resources/pack/configs/custom_bosses.toml`: the npc types
- `src/main/resources/drops/tables/custom-bosses/*.toml`: drop tables
- `.data/raw-cache/map/npcs/custom_bosses.toml`: spawns
- `src/main/resources/custom-bosses/index.txt`: the bosses the server loads

For anything the file can't express (custom mechanics, minions with their own fights, instances),
write a normal boss module with the boss DSL (`docs/boss-dsl.md`).

## NPC editor (visual)

Double-click **Open NPC editor.bat** (it opens http://localhost:8096 after ~25 seconds). Pick any
NPC to start from, then:

- **Add to it:** worn items (they fit the body and animate with it), parts of other NPCs, or any
  model id. Select a part to move, resize, turn, duplicate or mirror it, or untick it to hide it.
- **Colours:** click the model or a swatch, then change hue, saturation and lightness. Tick "Only
  change it on the selected part" to recolour one part.
- **Save NPC** bakes everything into one model (`pack/models/custom_npc_<id>.dat`) and writes the
  boss file `<id>.toml` with a simple punch attack. Edit that file for stats, attacks and drops;
  saving again in the editor only updates its look lines.
- **Build into game** runs the same build as Create bosses.bat. Stop the game server first, then
  start it again after the build and type `::boss <id>`.

Textured faces (glowing, metallic and similar textures) become flat colours when baked.
