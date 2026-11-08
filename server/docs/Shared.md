# Shared.FracturedArchive.js Spec

## Purpose
Core shared definition hub and runtime helper library for The Fractured Archive (Raids 4). Stores symbolic cache gameval names, client script numbers, sound IDs, music track IDs, spatial boundaries, static coordinates, party constraints, combat calculation helpers, and movement routines.

- **Source File**: `server/plugins/minigames/tfa/Shared.FracturedArchive.js` (lines 1–585)

---

## Gameval Names & Identifiers

### NPC Gamevals (`Shared.FracturedArchive.js:32-49`)
- `tfa_guardian_start` (ID: `16657`)(`Shared.FracturedArchive.js:33`)
- `tfa_guardian` (ID: `16659`)(`Shared.FracturedArchive.js:34`)
- `tfa_guardian_unshielded` (ID: `16660`)(`Shared.FracturedArchive.js:35`)
- `tfa_guardian_dead` (ID: `16658`)(`Shared.FracturedArchive.js:36`)
- `tfa_guardian_battery_inactive` (ID: `16661`)(`Shared.FracturedArchive.js:37`)
- `tfa_guardian_battery_active` (ID: `16662`)(`Shared.FracturedArchive.js:38`)
- `tfa_guardian_battery_destroyed` (ID: `16663`)(`Shared.FracturedArchive.js:39`)
- `archive_guardian_tentacle` (ID: `16664`)(`Shared.FracturedArchive.js:40`)
- `tfa_gathering_sprite` (ID: `16691`)(`Shared.FracturedArchive.js:41`)
- `tfa_room_navigator` (ID: `16700`)(`Shared.FracturedArchive.js:42`)
- `tfa_record_keeper` (ID: `16692`)(`Shared.FracturedArchive.js:43`)
- `tfa_wizard_apprentice` (ID: `16693`)(`Shared.FracturedArchive.js:44`)
- `BUILDERS`: `["alliance_builder_1" (ID: `16706`), "alliance_builder_2" (ID: `16707`), "alliance_builder_3" (ID: `16708`), "alliance_builder_4" (ID: `16709`)]` (`Shared.FracturedArchive.js:45`)
- `tfa_ivy_sophista_cutscene` (ID: `16729`)(`Shared.FracturedArchive.js:46`)
- `armacus_selles_cutscene` (ID: `16727`)(`Shared.FracturedArchive.js:47`)
- `eva_cashien_cutscene` (ID: `16728`)(`Shared.FracturedArchive.js:48`)

### Loc (Object) Gamevals (`Shared.FracturedArchive.js:50-66`)
- `luc2_raid_entry_multi` (ID: `62542`)(`Shared.FracturedArchive.js:51`)
- `tfa_lobby_raid_exit` (ID: `63009`)(`Shared.FracturedArchive.js:52`)
- `tfa_lobby_raid_entry` (ID: `62768`)(`Shared.FracturedArchive.js:53`)
- `tfa_grouping_board` (ID: `62767`)(`Shared.FracturedArchive.js:54`)
- `tfa_out_of_raid_scoreboard` (ID: `62773`)(`Shared.FracturedArchive.js:55`)
- `tfa_lobby_bankchest_open` (ID: `63275`)(`Shared.FracturedArchive.js:56`)
- `ROCK_ACTIVE`: `["tfa_gathering_rock_active01" (ID: `63266`), "tfa_gathering_rock_active02" (ID: `63267`), "tfa_gathering_rock_active03" (ID: `63268`)]` (`Shared.FracturedArchive.js:57`)
- `ROCK_INACTIVE`: `["tfa_gathering_rock_inactive01" (ID: `63269`), "tfa_gathering_rock_inactive02" (ID: `63270`), "tfa_gathering_rock_inactive03" (ID: `63271`)]` (`Shared.FracturedArchive.js:58`)
- `tfa_exit_large` (ID: `62766`)(`Shared.FracturedArchive.js:59`)
- `tfa_nexus_section_door_closed` (ID: `63094`)(`Shared.FracturedArchive.js:60`)
- `tfa_nexus_ocellus_door_closed` (ID: `63110`)(`Shared.FracturedArchive.js:61`)
- `tfa_nexus_ocellus_door_open` (ID: `63111`)(`Shared.FracturedArchive.js:62`)
- `tfa_guardian_mushroom_spawn` (ID: `62578`)(`Shared.FracturedArchive.js:63`)
- `tfa_guardian_mushroom_active` (ID: `62579`)(`Shared.FracturedArchive.js:64`)
- `tfa_guardian_mushroom_despawn` (ID: `62580`)(`Shared.FracturedArchive.js:65`)

### Item Gamevals (`Shared.FracturedArchive.js:67-69`)
- `ascension_shards` (ID: `34669`)(`Shared.FracturedArchive.js:68`)

### Animation (Sequence) Gamevals (`Shared.FracturedArchive.js:70-93`)
- `human_longcrawl` (ID: `2796`)(`Shared.FracturedArchive.js:71`)
- `emote_bow` (ID: `858`)(`Shared.FracturedArchive.js:72`)
- `emote_laugh` (ID: `861`)(`Shared.FracturedArchive.js:73`)
- `ROCK_RAISE`: `["crystal_ascension01_raise" (ID: `15064`), "crystal_ascension02_raise" (ID: `15065`), "crystal_ascension03_raise" (ID: `15066`)]` (`Shared.FracturedArchive.js:74`)
- `ROCK_LOWER`: `["crystal_ascension01_lower" (ID: `15067`), "crystal_ascension02_lower" (ID: `15068`), "crystal_ascension03_lower" (ID: `15069`)]` (`Shared.FracturedArchive.js:75`)
- `tfa_gathering_sprite_explode` (ID: `15063`)(`Shared.FracturedArchive.js:76`)
- `human_poh_build_floor` (ID: `3683`)(`Shared.FracturedArchive.js:77`)
- `npc_archive_guardian_spawn01` (ID: `14755`)(`Shared.FracturedArchive.js:78`)
- `npc_archive_guardian_idle01` (ID: `14745`)(`Shared.FracturedArchive.js:79`)
- `npc_archive_guardian_range_attack01` (ID: `14751`)(`Shared.FracturedArchive.js:80`)
- `npc_archive_guardian_melee_attack01` (ID: `14752`)(`Shared.FracturedArchive.js:81`)
- `npc_archive_guardian_special_attack01` (ID: `14753`)(`Shared.FracturedArchive.js:82`)
- `npc_archive_guardian_swoosh_attack01` (ID: `14750`)(`Shared.FracturedArchive.js:83`)
- `npc_archive_guardian_enraged_phase01` (ID: `14754`)(`Shared.FracturedArchive.js:84`)
- `npc_archive_guardian_idle_to_ground01` (ID: `14747`)(`Shared.FracturedArchive.js:85`)
- `npc_archive_guardian_ground_to_flying01` (ID: `14748`)(`Shared.FracturedArchive.js:86`)
- `npc_archive_guardian_death01` (ID: `14749`)(`Shared.FracturedArchive.js:87`)
- `npc_guardian_archive_tentacle_spawn01` (ID: `14771`)(`Shared.FracturedArchive.js:88`)
- `npc_guardian_archive_tentacle_attack01` (ID: `14768`)(`Shared.FracturedArchive.js:89`)
- `npc_guardian_archive_tentacle_despawn01` (ID: `14769`)(`Shared.FracturedArchive.js:90`)
- `guthixian_battery_despawn` (ID: `15025`)(`Shared.FracturedArchive.js:91`)
- `nightmare_infection_spotanim_idle` (`Shared.FracturedArchive.js:92`)

### Spotanim (Graphics & Projectiles) Gamevals (`Shared.FracturedArchive.js:94-107`)
- `vfx_guardian_spawn_idle_spotanim01` (ID: `4207`)(`Shared.FracturedArchive.js:95`)
- `vfx_guardian_spawn_spotanim01` (ID: `4206`)(`Shared.FracturedArchive.js:96`)
- `vfx_guardian_ranged_spotanim01` (ID: `4199`)(`Shared.FracturedArchive.js:97`)
- `vfx_guardian_ranged_projanim01` (ID: `4201`)(`Shared.FracturedArchive.js:98`)
- `vfx_guardian_ranged_hitanim01` (ID: `4200`)(`Shared.FracturedArchive.js:99`)
- `vfx_guardian_special_attack_spotanim01` (ID: `4205`)(`Shared.FracturedArchive.js:100`)
- `vfx_guardian_enraged_phase_spotanim01` (ID: `4204`)(`Shared.FracturedArchive.js:101`)
- `vfx_guardian_idletoground_spotanim01` (ID: `4202`)(`Shared.FracturedArchive.js:102`)
- `vfx_guardian_groundtoidle_spotanim01` (ID: `4203`)(`Shared.FracturedArchive.js:103`)
- `tfa_arena_sword_drop_explosion_instant` (ID: `4389`)(`Shared.FracturedArchive.js:104`)
- `vfx_guardian_tentacle_intro_spotanim01` (ID: `4208`)(`Shared.FracturedArchive.js:105`)
- `vfx_ocellus_null` (ID: `4345`)(`Shared.FracturedArchive.js:106`)

### Varbits & Varps (`Shared.FracturedArchive.js:108-124`)
- `varbit.wgs_tfa_shortcut_unlocked` (`Shared.FracturedArchive.js:109`)
- `varbit.tfa_miniquest` (`Shared.FracturedArchive.js:110`)
- `varbit.tfa_lobby_friends_filter` (`Shared.FracturedArchive.js:111`)
- `varbit.tfa_client_partystatus` (`Shared.FracturedArchive.js:112`)
- `varbit.tfa_client_partyslot` (`Shared.FracturedArchive.js:113`)
- `varbit.SLOTS`: `["tfa_client_p0", "tfa_client_p1", "tfa_client_p2", "tfa_client_p3", "tfa_client_p4", "tfa_client_p5", "tfa_client_p6", "tfa_client_p7"]` (`Shared.FracturedArchive.js:114`)
- `varbit.tfa_client_spectate_mode` (`Shared.FracturedArchive.js:115`)
- `varbit.tfa_spectate_slot` (`Shared.FracturedArchive.js:116`)
- `varbit.cutscene_status` (`Shared.FracturedArchive.js:117`)
- `varbit.minimap_state` (`Shared.FracturedArchive.js:118`)
- `varp.tfa_mycontroller` (`Shared.FracturedArchive.js:121`)
- `varp.tfa_gathering_coord_temp` (`Shared.FracturedArchive.js:122`)
- `varp.hpbar_hud_show_extra_bar` (`Shared.FracturedArchive.js:123`)

### Interfaces & Components (`Shared.FracturedArchive.js:125-152`)
- `iface.tfa_hud` (`Shared.FracturedArchive.js:126`)
- `iface.tfa_lobby` (`Shared.FracturedArchive.js:127`)
- `iface.tfa_partydetails` (`Shared.FracturedArchive.js:128`)
- `iface.tfa_partylist` (`Shared.FracturedArchive.js:129`)
- `iface.tfa_spectate_hud_inv` (`Shared.FracturedArchive.js:130`)
- `iface.tfa_chests` (`Shared.FracturedArchive.js:131`)
- `iface.tfa_stats` (`Shared.FracturedArchive.js:132`)
- `iface.fade_overlay` (`Shared.FracturedArchive.js:133`)
- `iface.inventory` (`Shared.FracturedArchive.js:134`)
- `iface.combat_interface` (`Shared.FracturedArchive.js:135`)
- `component.tfa_lobby:names` (`Shared.FracturedArchive.js:138`)
- `component.tfa_hud:content_names` (`Shared.FracturedArchive.js:139`)
- `component.tfa_partylist:contents` (`Shared.FracturedArchive.js:140`)
- `component.tfa_partylist:list` (`Shared.FracturedArchive.js:141`)
- `component.tfa_partydetails:pausebuttons` (`Shared.FracturedArchive.js:142`)
- `component.tfa_spectate_hud_inv:items` (`Shared.FracturedArchive.js:143`)
- `component.tfa_chests:bank` (`Shared.FracturedArchive.js:144`)
- `component.tfa_chests:inventory` (`Shared.FracturedArchive.js:145`)
- `component.tfa_chests:discard` (`Shared.FracturedArchive.js:146`)
- `component.tfa_chests:items` (`Shared.FracturedArchive.js:147`)
- `component.toplevel_osrs_stretch:overlay_hud` (`Shared.FracturedArchive.js:148`)
- `component.toplevel_osrs_stretch:overlay_atmosphere` (`Shared.FracturedArchive.js:149`)
- `component.toplevel_osrs_stretch:side3` (`Shared.FracturedArchive.js:150`)
- `component.toplevel_osrs_stretch:side0` (`Shared.FracturedArchive.js:151`)

---

## Client Scripts (`Shared.FracturedArchive.js:156-175`)
- `SCRIPT.PARTY_ROW = 10094`: Party list rows formatted as `(row, "8 names|size|preferred size|?|mode|?")` (`Shared.FracturedArchive.js:158`)
- `SCRIPT.PARTY_MEMBER = 10053`: Party details member line `(rights, "name|combat|levels...|0|0")` (`Shared.FracturedArchive.js:160`)
- `SCRIPT.PARTY_APPLICANT = 10058`: Party details applicant line `("name|combat|levels...|0|0")` (`Shared.FracturedArchive.js:162`)
- `SCRIPT.PARTY_FOOTER = 10060`: Party details footer and settings (`Shared.FracturedArchive.js:164`)
- `SCRIPT.HUD_NAMES = 10042`: Raid HUD 8 names (`Shared.FracturedArchive.js:166`)
- `SCRIPT.HUD_TIMER = 10036`: Raid HUD timer `(ticks, 1 while not started)` (`Shared.FracturedArchive.js:168`)
- `SCRIPT.RAID_ENTER = 10013`: Executed as the raid map loads (`Shared.FracturedArchive.js:170`)
- `SCRIPT.FADE = 948`: Fade overlay transition `(fromColor, fromAlpha, toColor, toAlpha, cycles)` (`Shared.FracturedArchive.js:172`)
- `SCRIPT.SPRITE_SHARDS = 7192`: Gathering sprite shards flying animation (`Shared.FracturedArchive.js:174`)

---

## Sounds & Music

### Sound Effects (`Shared.FracturedArchive.js:178-187`)
- `CRAWL`: `2454` (`Shared.FracturedArchive.js:179`)
- `ROCK_SHIFT`: `2661` (`Shared.FracturedArchive.js:180`)
- `SHARD`: `3600` (`Shared.FracturedArchive.js:181`)
- `SPRITE_APPEAR`: `10391` (`Shared.FracturedArchive.js:182`)
- `SPRITE_SHATTER`: `10467` (`Shared.FracturedArchive.js:183`)
- `MUSHROOM_POP`: `12175` (`Shared.FracturedArchive.js:184`)
- `TENTACLE`: `12218` (`Shared.FracturedArchive.js:185`)
- `BATTERY_EXPLODE`: `12184` (`Shared.FracturedArchive.js:186`)

### Music Tracks (`Shared.FracturedArchive.js:190-195`)
- `INTO_THE_ARCHIVE`: `891` (`Shared.FracturedArchive.js:191`)
- `IN_RAID`: `147` (`Shared.FracturedArchive.js:192`)
- `ARCHIVE_GUARDIAN`: `887` (`Shared.FracturedArchive.js:193`)
- `FAILED_JINGLE`: `90` (`Shared.FracturedArchive.js:194`)

---

## Spatial Map Coordinates & Regions

### Regions & Boundaries (`Shared.FracturedArchive.js:197-208`)
- **Lobby (Region 16470)**: `minX: 4096, maxX: 4159, minY: 5504, maxY: 5567, z: 0` (`Shared.FracturedArchive.js:198`)
- **Archive Map Squares**: `[[64, 87], [65, 87], [63, 86], [65, 88], [65, 86], [64, 88], [64, 90]]` (`Shared.FracturedArchive.js:204`)
- **Archive Planes**: `[0, 1, 2, 3]` (`Shared.FracturedArchive.js:205`)
- **Chasm Map Square**: `minX: 4032, maxX: 4095, minY: 4544, maxY: 4607` (`Shared.FracturedArchive.js:208`)

### Key Landmark Tiles (`Shared.FracturedArchive.js:210-228`)
- `LOBBY_ARRIVAL`: `{ x: 4127, y: 5508, z: 0 }` (`Shared.FracturedArchive.js:212`)
- `INTRO_START`: `{ x: 4131, y: 5540, z: 0 }` (`Shared.FracturedArchive.js:214`)
- `INTRO_END`: `{ x: 4135, y: 5548, z: 0 }` (`Shared.FracturedArchive.js:215`)
- `RAID_ARRIVAL`: `{ x: 4127, y: 5571, z: 0 }` (`Shared.FracturedArchive.js:217`)
- `SPECTATE`: `{ x: 4097, y: 5569, z: 0 }` (`Shared.FracturedArchive.js:219`)
- `SPECTATOR_LEAVE`: `{ x: 4117, y: 5546, z: 0 }` (`Shared.FracturedArchive.js:221`)
- `WIPE_RETURN`: `{ x: 4130, y: 5560, z: 0 }` (`Shared.FracturedArchive.js:223`)
- `LEAVE`: `{ x: 4128, y: 5559, z: 0 }` (`Shared.FracturedArchive.js:225`)
- `CHASM_EXIT`: `{ x: 4053, y: 4568, z: 0 }` (`Shared.FracturedArchive.js:227`)

---

## Timings, Mechanics & Constraints
- `MAX_PARTY_SIZE`: `8` (`Shared.FracturedArchive.js:231`)
- `MAX_APPLICANTS`: `8` (`Shared.FracturedArchive.js:232`)
- `LIST_ROWS`: `45` (`Shared.FracturedArchive.js:234`)
- `SLOT`: `EMPTY = 0, DEAD = 30, AWAY = 31, HEALTH_MAX = 27` (`Shared.FracturedArchive.js:237`)
- `fade`: 50 client cycles transition via `SCRIPT.FADE` (`Shared.FracturedArchive.js:388`)
- `damageNow`: Direct hit applied immediately with `HitDamage` (`Shared.FracturedArchive.js:453-457`)
- `projectile`: Converts end client cycles to game ticks using `Math.ceil(end / 30)`. Heights divided by 4 (`Shared.FracturedArchive.js:485-490`).
- `forceMove`: Task duration calculated as `Math.max(1, Math.ceil(cycles / 30)) + 1` ticks (`Shared.FracturedArchive.js:515`).
- `questComplete`: Emits `"quest:is-complete"` for key `"while_guthix_sleeps"` (`Shared.FracturedArchive.js:569-571`).

---

## Completeness
**Complete**: Full shared utility and gameval dictionary implementation.
