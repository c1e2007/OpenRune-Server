"""
Deathplate set + Weapon XX: inventory sprites drawn pixel by pixel.

Each sprite is a 36x32 indexed image (item inside the 30x30 safe area, 2px padding). Shapes are
drawn as *materials*; every material pixel is then shaded from a top-left light with exactly the
tones the style bible allows (metal 3 tones + banded specular, bone/cloth flat 2-tone), and every
empty pixel touching the item becomes the 1px outline (a dark desaturated plum, never pure black).

Run:  python draw_deathplate.py [out_dir]
Writes <item>.png (36x32) and <item>_x10.png (preview), plus deathplate_sheet_x8.png.
"""
import math
import os
import sys

from PIL import Image, ImageDraw

W, H = 36, 32

# ---------------------------------------------------------------- shared indexed palette (12 + clear)
PALETTE = [
    (0, 0, 0),          # 0 transparent
    (0x2B, 0x1E, 0x26), # 1 outline (dark plum, tint of the whole set)
    (0x3C, 0x3A, 0x46), # 2 steel shadow
    (0x5F, 0x5D, 0x6C), # 3 steel base
    (0xA3, 0xA1, 0xB3), # 4 steel highlight
    (0xA3, 0x95, 0x7A), # 5 bone shadow
    (0xDD, 0xD2, 0xB8), # 6 bone base
    (0x56, 0x1A, 0x20), # 7 cloth shadow (oxblood)
    (0x8C, 0x2B, 0x31), # 8 cloth base
    (0x7A, 0x5A, 0x24), # 9 brass shadow
    (0xB8, 0x8A, 0x34), # 10 brass base
    (0xE9, 0xC5, 0x65), # 11 brass highlight
    (0xD8, 0x26, 0x3A), # 12 blood eye (accent, not glowing)
]
OUTLINE, EYE = 1, 12

# materials drawn into the label map
CLEAR, STEEL, BONE, CLOTH, BRASS, VOID, GEM = 0, 1, 2, 3, 4, 5, 6
TONES = {  # material -> (shadow, base, highlight)
    STEEL: (2, 3, 4),
    BONE: (5, 6, 6),   # flat 2-tone
    CLOTH: (7, 8, 8),  # flat 2-tone
    BRASS: (9, 10, 11),
}


class Sprite:
    def __init__(self):
        self.label = Image.new("L", (W, H), CLEAR)
        self.d = ImageDraw.Draw(self.label)
        self.band = set()  # pixels forced to the metal highlight (specular bands)

    # ---- drawing in materials
    def poly(self, pts, m):
        self.d.polygon([(round(x), round(y)) for x, y in pts], fill=m)

    def rect(self, x0, y0, x1, y1, m):
        self.d.rectangle([x0, y0, x1, y1], fill=m)

    def ellipse(self, cx, cy, rx, ry, m):
        self.d.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=m)

    def line(self, pts, m, width=1):
        self.d.line([(round(x), round(y)) for x, y in pts], fill=m, width=width)

    def px(self, x, y, m):
        if 0 <= x < W and 0 <= y < H:
            self.label.putpixel((x, y), m)

    def curve(self, p0, p1, p2, m, width=1, steps=24):
        """Quadratic bezier from p0 to p2 bending toward p1."""
        pts = []
        for i in range(steps + 1):
            t = i / steps
            x = (1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0]
            y = (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1]
            pts.append((x, y))
        self.line(pts, m, width)

    def spec_band(self, pts):
        """Marks a hard specular stripe (only applied over metal)."""
        for x, y in pts:
            self.band.add((round(x), round(y)))

    # ---- shading and outline
    def render(self):
        lab = self.label.load()
        out = Image.new("P", (W, H), 0)
        out.putpalette([c for rgb in PALETTE for c in rgb])
        o = out.load()

        def mat(x, y):
            return lab[x, y] if 0 <= x < W and 0 <= y < H else CLEAR

        for y in range(H):
            for x in range(W):
                m = mat(x, y)
                if m == CLEAR:
                    continue
                if m == VOID:
                    o[x, y] = OUTLINE
                    continue
                if m == GEM:
                    o[x, y] = EYE
                    continue
                sh, base, hi = TONES[m]
                lit = mat(x - 1, y) != m or mat(x, y - 1) != m        # facing the top-left light
                dark = mat(x + 1, y) != m or mat(x, y + 1) != m       # facing away
                if m in (STEEL, BRASS) and (x, y) in self.band:
                    o[x, y] = hi
                elif dark and not lit:
                    o[x, y] = sh
                elif lit and not dark and m in (STEEL, BRASS):
                    o[x, y] = hi
                else:
                    o[x, y] = base
        # 1px outline around the whole item
        for y in range(H):
            for x in range(W):
                if mat(x, y) != CLEAR:
                    continue
                if any(mat(x + dx, y + dy) != CLEAR for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                    o[x, y] = OUTLINE
        return out


# ===================================================================================== items

def deathplate_helm():
    s = Sprite()
    # dome
    s.ellipse(18, 15, 9, 9, STEEL)
    # flared cheek guards
    s.poly([(10, 17), (13, 17), (14, 26), (9, 27), (8, 22)], STEEL)
    s.poly([(26, 17), (23, 17), (22, 26), (27, 27), (28, 22)], STEEL)
    # face: a cage of three bone ribs over the dark opening (motif x3)
    s.rect(13, 14, 23, 24, VOID)
    for y, sag in ((15, 1), (18, 1), (21, 2)):
        s.curve((12, y), (18, y + sag), (24, y), BONE)
    s.line([(18, 14), (18, 24)], BONE)  # nasal "sternum"
    # brass brow band
    s.line([(9, 12), (27, 12)], BRASS)
    s.line([(10, 13), (26, 13)], BRASS)
    # rib crest: three curved bone horns rising from the crown (motif again)
    s.curve((18, 7), (17, 4), (18, 1), BONE, width=2)
    s.curve((13, 8), (10, 5), (9, 2), BONE, width=2)
    s.curve((23, 8), (26, 5), (27, 2), BONE, width=2)
    # blood eye on the brow
    s.px(18, 10, GEM)
    s.px(17, 10, BRASS); s.px(19, 10, BRASS)
    # specular band across the dome
    s.spec_band([(12 + i, 9 + i // 3) for i in range(5)])
    return s


def deathplate_body():
    s = Sprite()
    # torso shell
    s.poly([(9, 8), (26, 8), (24, 24), (11, 24)], STEEL)
    # arms (plated)
    s.poly([(3, 12), (9, 12), (9, 25), (4, 26)], STEEL)
    s.poly([(32, 12), (26, 12), (26, 25), (31, 26)], STEEL)
    s.rect(4, 22, 8, 23, BRASS); s.rect(27, 22, 31, 23, BRASS)   # bracer bands
    # pauldrons: domed, each clamped by three bone rib flanges (motif)
    s.ellipse(7, 9, 5, 4, STEEL)
    s.ellipse(28, 9, 5, 4, STEEL)
    for k in range(3):
        s.curve((3 + k, 12 - k), (5 + k, 6 - k), (9 + k, 6), BONE)
        s.curve((32 - k, 12 - k), (30 - k, 6 - k), (26 - k, 6), BONE)
    # ribcage on the chest: three ribs each side bending out from the sternum (motif)
    for y in (12, 15, 18):
        s.curve((17, y), (13, y - 1), (11, y + 2), BONE)
        s.curve((18, y), (22, y - 1), (24, y + 2), BONE)
    s.line([(17, 9), (17, 22)], BRASS)  # sternum ridge
    s.line([(18, 9), (18, 22)], BRASS)
    # oxblood skirt under the plate, torn hem
    s.poly([(11, 24), (24, 24), (25, 29), (22, 27), (20, 30), (17, 27), (15, 30), (12, 27), (10, 29)], CLOTH)
    s.line([(11, 24), (24, 24)], BRASS)
    # blood eye at the throat
    s.px(17, 8, GEM); s.px(18, 8, GEM)
    s.spec_band([(12 + i, 10 + i // 2) for i in range(4)])
    return s


def deathplate_legs():
    s = Sprite()
    # belt
    s.rect(10, 3, 25, 5, BRASS)
    # legs (taper to greaves)
    s.poly([(10, 6), (17, 6), (17, 15), (16, 29), (11, 29), (10, 16)], STEEL)
    s.poly([(18, 6), (25, 6), (25, 16), (24, 29), (19, 29), (18, 15)], STEEL)
    # tassets: three bone rib bands on each thigh (motif)
    for y in (8, 11, 14):
        s.curve((10, y), (13, y + 1), (16, y), BONE)
        s.curve((19, y), (22, y + 1), (25, y), BONE)
    # oxblood loincloth hanging from the belt, pointed
    s.poly([(15, 6), (20, 6), (20, 15), (17, 19), (15, 15)], CLOTH)
    # knee spikes (rib tips pointing out)
    s.poly([(10, 18), (6, 19), (10, 21)], BONE)
    s.poly([(25, 18), (29, 19), (25, 21)], BONE)
    # blood eye on the buckle
    s.px(17, 4, GEM); s.px(18, 4, GEM)
    s.spec_band([(11, 18 + i) for i in range(4)] + [(19, 18 + i) for i in range(4)])
    return s


def weapon_xx():
    """Two-handed crossbow with a throwing axe clipped to its prod; drawn on the diagonal."""
    s = Sprite()
    grip = (6, 27)
    front = (24, 9)
    # stock
    s.line([grip, front], STEEL, width=3)
    # grip wrap
    s.line([(5, 28), (9, 24)], CLOTH, width=3)
    # prod: rib-shaped limbs, perpendicular to the stock, bowed back toward the grip (motif)
    s.curve((15, 3), (18, 9), (21, 11), BONE, width=2)
    s.curve((30, 17), (24, 14), (22, 12), BONE, width=2)
    # string back to the latch
    s.line([(15, 4), (18, 15)], BONE)
    s.line([(29, 17), (18, 15)], BONE)
    # throwing axe clipped on the front: crescent blade
    s.poly([(24, 6), (26, 1), (29, 1), (32, 4), (32, 8), (29, 11), (25, 11), (27, 8)], STEEL)
    s.curve((26, 1), (32, 2), (32, 8), BONE)             # honed bone-white cutting edge
    s.line([(22, 10), (25, 7)], BRASS, width=2)        # binding
    # third rib motif: a rib guard over the trigger
    s.curve((11, 19), (13, 23), (16, 21), BONE)
    # blood eye on the stock
    s.px(14, 18, GEM)
    s.spec_band([(27, 4), (28, 5), (29, 6), (28, 3)])
    return s


ITEMS = {
    "deathplate_helm": deathplate_helm,
    "deathplate_platebody": deathplate_body,
    "deathplate_platelegs": deathplate_legs,
    "weapon_xx": weapon_xx,
}


def main():
    out_dir = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.abspath(__file__))
    os.makedirs(out_dir, exist_ok=True)
    sprites = []
    for name, fn in ITEMS.items():
        img = fn().render()
        colours = len({p for p in img.get_flattened_data() if p != 0})
        assert colours <= 12, f"{name}: {colours} colours"
        img.info["transparency"] = 0
        img.save(os.path.join(out_dir, f"{name}.png"), transparency=0)
        img.convert("RGBA").resize((W * 10, H * 10), Image.NEAREST).save(os.path.join(out_dir, f"{name}_x10.png"))
        sprites.append((name, img))
        print(f"{name}: {colours} colours")
    # contact sheet on the inventory background colour
    scale = 8
    sheet = Image.new("RGB", (len(sprites) * (W + 4) * scale, (H + 4) * scale), (0x3E, 0x35, 0x29))
    for i, (_, img) in enumerate(sprites):
        big = img.convert("RGBA").resize((W * scale, H * scale), Image.NEAREST)
        sheet.paste(big, (i * (W + 4) * scale + 2 * scale, 2 * scale), big)
    sheet.save(os.path.join(out_dir, "deathplate_sheet_x8.png"))


if __name__ == "__main__":
    main()
