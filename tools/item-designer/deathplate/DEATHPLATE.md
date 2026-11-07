# Deathplate & Weapon XX — the Sanctum's raid rewards

A four-item ranged set dropped by Dezion, final boss of the Sanctum. Sprites are drawn by
`draw_deathplate.py` (run `python draw_deathplate.py` → `*.png`, `*_x10.png`, `deathplate_sheet_x8.png`).

**Set motif — the Bound Rib.** Curved bone ribs clamped around blackened steel, like a ribcage locked
shut on something still alive. Every item repeats the rib 2–3 times; every item carries one
**blood eye** (a single crimson gem, not glowing — this is not a magic tier).

**Tier:** raid (above Masori (f)). Material logic: blackened steel plate (metal, banded specular),
bone ribs (flat 2-tone), oxblood cloth (flat 2-tone), brass fittings (metal).

## Shared palette (indexed, 12 colours + transparent)

| # | Hex | Role |
|---|---|---|
| 0 | — | transparent |
| 1 | `#2B1E26` | outline (dark plum, desaturated tint of the set; never pure black). Also the face-cage void |
| 2 | `#3C3A46` | steel shadow |
| 3 | `#5F5D6C` | steel base |
| 4 | `#A3A1B3` | steel highlight / specular band |
| 5 | `#A3957A` | bone shadow |
| 6 | `#DDD2B8` | bone base |
| 7 | `#561A20` | cloth shadow (oxblood) |
| 8 | `#8C2B31` | cloth base |
| 9 | `#7A5A24` | brass shadow |
| 10 | `#B88A34` | brass base |
| 11 | `#E9C565` | brass highlight |
| 12 | `#D8263A` | blood eye (accent) |

Light is top-left on every sprite: pixels facing up/left take the highlight, pixels facing
down/right the shadow; bone and cloth stay flat 2-tone. Hard edges, no anti-aliasing.

---

## 1. Deathplate helm

**Stats** (head slot) · Requirements: 92 Ranged, 75 Defence · Weight 2.7 kg

| Attack | | Defence | | Other | |
|---|---|---|---|---|---|
| Stab | 0 | Stab | +40 | Ranged strength | +3 |
| Slash | 0 | Slash | +42 | Prayer | +1 |
| Crush | 0 | Crush | +38 | | |
| Magic | −6 | Magic | +6 | | |
| Ranged | **+14** | Ranged | +45 | | |

**Lore.** *The Deathplate helm is a full helm forged around a cage of bone. Its wearer looks out between
three ribs that were, by most accounts, somebody else's. Three more crown the brow, and a single blood
eye stares from above the visor. Dezion never takes it off.*

**Silhouette.** Rounded dome; three curved horns rising from the crown (centre straight, sides sweeping
outward); cheek guards that flare out below the jaw line. Blackout test: the three-horn crown plus flared
base reads instantly as "helm", and as no existing helm (no visor slit, no fin, no single spike).

**Pixel notes.** Dome ellipse centred (18,15). Face opening (13–23, 14–24) filled with the outline void,
crossed by three sagging bone ribs at y 15/18/21 and a vertical nasal rib at x 18 (motif ×1).
Double brass brow band at y 12–13. Horns 2px wide from (18,7)/(13,8)/(23,8) (motif ×2). Blood eye
at (18,10) in a brass setting. Specular band on the upper-left dome (12–16, 9–10). Shadow falls on the
right cheek guard and the lower rims.

**Image prompt.** *Old School RuneScape inventory sprite, 36x32 pixel art, full helm of blackened
steel with a cage of three bone ribs across the face, three curved bone horns on the crown, double
brass brow band, one small crimson gem above the visor, 1px dark plum outline, 3-tone hard shading,
light from top-left, transparent background.* Negatives: *no gradients, no anti-aliasing, no bloom, no
glow, no text, no soft shadows, no dithering.*

**Concept sheet prompt.** *Three-view OSRS item concept sheet: (1) the 36x32 inventory sprite at 8x,
(2) the helm worn on a low-poly OSRS player model in 3/4 view showing the rib cage over the face and
horns, (3) close-up of the brow band and blood-eye gem; flat colours, Jagex style, dark neutral backdrop.*

---

## 2. Deathplate platebody

**Stats** (body slot) · Requirements: 92 Ranged, 75 Defence · Weight 9.1 kg

| Attack | | Defence | | Other | |
|---|---|---|---|---|---|
| Stab | 0 | Stab | +110 | Ranged strength | +5 |
| Slash | 0 | Slash | +104 | Prayer | +2 |
| Crush | 0 | Crush | +96 | | |
| Magic | −18 | Magic | +14 | | |
| Ranged | **+47** | Ranged | +120 | | |

**Lore.** *A platebody whose chest is held shut by its own ribs. The plate beneath is blackened from
something hotter than any forge; the oxblood skirt is stiff with what the Sanctum's archivists
politely call "dye". It is the heaviest ranged armour known, and somehow the quietest.*

**Silhouette.** Two big domed pauldrons sitting higher than the collar, a shell that tapers sharply to
the waist, plated arms, and a torn cloth skirt with a jagged hem. Blackout test: the "pauldrons above
the collar plus jagged skirt" outline belongs to no existing body.

**Pixel notes.** Shell polygon (9,8)–(26,8)–(24,24)–(11,24). Pauldron ellipses at (7,9) and (28,9),
each clamped by three stacked bone rib flanges (motif ×1). Ribcage: three ribs per side curving out
from a double brass sternum at x 17–18, y 12/15/18 (motif ×2). Arms (3–9 / 26–32, y 12–26) with brass
bracers at y 22–23. Oxblood skirt below a brass waist line, hem zig-zag. Blood eye at the throat
(17–18, 8). Specular band on the upper-left chest; shadow down the right flank and under each rib.

**Image prompt.** *OSRS inventory sprite, 36x32 pixel art, heavy blackened-steel platebody, bone
ribcage clamped across the chest around a brass sternum, domed pauldrons each held by three bone rib
flanges, brass bracers, torn oxblood cloth skirt, crimson gem at the throat, 1px dark plum outline,
3-tone hard shading, top-left light, transparent background.* Negatives as above.

**Concept sheet prompt.** *Three views: inventory sprite at 8x; worn on an OSRS player model front 3/4
(ribcage, pauldrons, skirt); close-up of a pauldron's rib flanges and brass trim; Jagex flat-shaded style.*

---

## 3. Deathplate platelegs

**Stats** (legs slot) · Requirements: 92 Ranged, 75 Defence · Weight 7.2 kg

| Attack | | Defence | | Other | |
|---|---|---|---|---|---|
| Stab | 0 | Stab | +70 | Ranged strength | +3 |
| Slash | 0 | Slash | +66 | Prayer | +1 |
| Crush | 0 | Crush | +62 | | |
| Magic | −12 | Magic | +10 | | |
| Ranged | **+30** | Ranged | +78 | | |

**Lore.** *Each thigh is banded by three ribs; each knee ends in one more. The loincloth hangs from a
buckle set with a blood eye, which some wearers swear blinks.*

**Silhouette.** Brass belt, two tapering plate legs with a gap below the hip, a pointed cloth tabard
hanging between them, and a bone spike jutting sideways from each knee. Blackout test: the sideways
knee spikes make the outline unmistakable.

**Pixel notes.** Belt (10–25, 3–5). Legs from y 6 to 29 tapering inward. Three bone rib bands per
thigh at y 8/11/14 (motif ×1), knee spikes as rib tips at y 18–21 (motif ×2). Oxblood loincloth
(15–20, 6–19, pointed). Blood eye on the buckle (17–18, 4). Specular strip down each shin's left edge
(x 11 and 19, y 18–21).

**Image prompt.** *OSRS inventory sprite, 36x32 pixel art, blackened-steel platelegs with three bone rib
bands on each thigh, bone spikes jutting from the knees, brass belt with a crimson gem buckle, pointed
oxblood loincloth, 1px dark plum outline, hard 3-tone shading, top-left light.* Negatives as above.

**Concept sheet prompt.** *Three views: inventory sprite at 8x; worn, side 3/4 showing the knee spikes;
close-up of the belt buckle and rib bands.*

---

## 4. Weapon XX (name TBD)

A single **two-handed** ranged weapon: a heavy crossbow whose prod carries a clip-on **throwing axe**.
The axe is thrown, not swung; it returns to the clip (no ammo). Charges: **reserved, not used yet** —
the item has a charge slot so a later update can make either mode consume them.

**Requirements:** 90 Ranged · **Two-handed** · Weight 4.5 kg · No ammunition (built-in bolts and returning axe)

| Attack | | Defence | | Other | |
|---|---|---|---|---|---|
| Stab | 0 | Stab | +5 | Ranged strength | **+95** (built in) |
| Slash | 0 | Slash | +5 | Prayer | 0 |
| Crush | 0 | Crush | +5 | | |
| Magic | −10 | Magic | 0 | | |
| Ranged | **+105** | Ranged | +5 | | |

**Modes** (switch with *Operate*):

| Mode | Speed (accurate / rapid) | Range (long) | Notes |
|---|---|---|---|
| Crossbow | 5 / 4 ticks | 8 (10) | Fires bone bolts from the stock |
| Throwing axe | 4 / 3 ticks | 5 (7) | Hurls the axe; +10% accuracy, −20% max hit; it returns next tick |

*Positioning:* strong without a crystal-armour dependency (unlike the Bow of faerdhinen), below a
Twisted bow against high-magic targets. The axe mode trades damage for speed at close range.

**Lore.** *Dezion's crossbow was a siege weapon until he bolted an executioner's axe to its prod. In his
hands, the bolt and the blade arrive at the same time. The weapon has no name: everyone who heard it
spoken is in the Sanctum's ossuary.*

**Silhouette.** Drawn on the diagonal: wrapped grip bottom-left, long stock, a bowed bone prod swept
back like a pair of ribs, and a crescent axe head clipped beyond the prod at the top-right. Blackout
test: crossbow + crescent blade on one diagonal is unlike any existing crossbow, axe or thrownaxe.

**Pixel notes.** Stock 3px wide from (6,27) to (24,9); oxblood grip wrap (5–9, 24–28). Prod limbs are
2px bone curves bowed toward the grip (motif ×1, ×2); bone string back to the latch at (18,15). Crescent
axe head (24–32, 1–11) with a bone-white cutting edge along its outer arc and a brass binding to the
stock. Rib trigger guard (11–16, 19–23) (motif ×3). Blood eye on the stock (14,18). Specular band
across the blade's upper face.

**Image prompt.** *OSRS inventory sprite, 36x32 pixel art, diagonal two-handed heavy crossbow of
blackened steel with bone limbs swept back like ribs, a crescent throwing-axe head clipped to the front
with a pale bone edge and brass binding, oxblood-wrapped grip, small crimson gem on the stock, 1px dark
plum outline, 3-tone hard shading, top-left light.* Negatives as above.

**Concept sheet prompt.** *Three views: inventory sprite at 8x; held two-handed by an OSRS player
mid-fire, axe clipped on the prod; close-up of the axe head unclipping from the prod.*

---

## Self-critique

| Item | What a lazy artist would have done | Silhouette check |
|---|---|---|
| Helm | Recoloured a Torva or Justiciar helm and stuck a skull on the front | Three-horn crest over a rib cage, no visor slit: original |
| Platebody | Torva body with red cloth, or a skull centrepiece on the chest | Raised domed pauldrons, tapered shell, jagged skirt: original |
| Platelegs | Plain plate legs with a coloured stripe | Sideways knee spikes plus pointed tabard: original |
| Weapon XX | An Armadyl crossbow sprite with an axe pasted on, or two separate items | One diagonal: grip, swept rib prod and crescent blade together: original |

**Known compromises:** at 36×32 the ribcage motif relies on bone-on-steel contrast, so the chest ribs
are 1px; the platebody's arms merge into the shell outline at this size (accepted, as on many OSRS
bodies). All four sprites stay at or under 12 colours (checked by the script).
