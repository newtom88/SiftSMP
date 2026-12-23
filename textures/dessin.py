"""Dessine les textures 16 x 16 des objets maison. Tout est original, calculé pixel par pixel."""
from PIL import Image

N = 16

# Du plus sombre (contour) au plus clair (reflet)
FER = ["#2f3238", "#6d737c", "#a3a9b1", "#d2d6db", "#ffffff"]
DIAMANT = ["#0c3f47", "#1d8f93", "#37cfc7", "#7ff0e4", "#e2fffb"]
NETHERITE = ["#16121a", "#332d38", "#4d4552", "#6f6473", "#a08f9c"]
BOIS = ["#2b1a0b", "#5a3a1a", "#80562a", "#a5743c", "#c79455"]
BLAZE = ["#5a2a00", "#b5650a", "#e79a1b", "#ffcb45", "#fff1a0"]
BRAISE = ["#4a1200", "#b43a08", "#f07a17", "#ffb63a", "#fff0a8"]
PIERRE = ["#1f1f23", "#3d3d44", "#5b5b64", "#7d7d88", "#a3a3ad"]
OS = ["#4d4632", "#9b9273", "#cfc7a4", "#ebe5cb", "#fffdf0"]
CUIR = ["#2e1407", "#6b3214", "#94501f", "#b96f31", "#dc9850"]
OR = ["#5b3a04", "#b57a12", "#e6b12a", "#ffdc5c", "#fff7b8"]
SANG = ["#3a0410", "#8f1230", "#d42a4c", "#ff6680", "#ffc4cc"]
AMBRE = ["#4d2a02", "#a8660c", "#e39b1e", "#ffc94f", "#fff0b0"]
OMBRE = ["#0f0820", "#2f1c55", "#533390", "#8459c9", "#cda8ff"]
AME = ["#04262b", "#0b6470", "#16a7b0", "#5be3df", "#dcfffb"]
VERRE = ["#3b5563", "#7fa3b3", "#b5d2dd", "#dceef4", "#ffffff"]
NACRE = ["#3a2440", "#8a5f86", "#c79bb8", "#ecd0de", "#ffffff"]
VERT = ["#0d3a16", "#1f7a30", "#3fb04b", "#7fdc78", "#d2ffca"]


def rgb(code):
    return tuple(int(code[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


class Dessin:
    """Des formes empilées ; chacune reçoit son contour et sa lumière (en haut à gauche)."""

    def __init__(self):
        self.image = Image.new("RGBA", (N, N))

    def forme(self, dedans, tons):
        if not callable(dedans):
            pixels = set(dedans)
            dedans = lambda x, y: (x, y) in pixels
        zone = {(x, y) for x in range(N) for y in range(N) if dedans(x, y)}
        for x, y in zone:
            bas = (x, y + 1) not in zone or (x + 1, y) not in zone
            haut = (x, y - 1) not in zone or (x - 1, y) not in zone
            if bas:
                ton = 0
            elif haut:
                ton = 3
            else:
                ton = 2 if (x + 1, y + 1) in zone and (x + 1, y + 2) in zone else 1
            self.image.putpixel((x, y), rgb(tons[ton]))
        return self

    def points(self, couleur, *positions):
        for position in positions:
            self.image.putpixel(position, rgb(couleur))
        return self

    def manche(self, tons, debut=0, fin=13):
        """Diagonale depuis le coin bas gauche, large de deux pixels plus une ombre."""
        for i in range(debut, fin):
            x, y = 1 + i, 14 - i
            if x < N and y >= 0:
                self.points(tons[3 if i % 3 else 2], (x, y))
            if y + 1 < N:
                self.points(tons[1], (x, y + 1))
            if x - 1 >= 0:
                self.points(tons[0], (x - 1, y))
        return self


def carte(texte):
    """Lit un dessin ASCII : un ensemble de pixels par lettre."""
    formes = {}
    for y, ligne in enumerate(texte.strip("\n").split("\n")):
        for x, lettre in enumerate(ligne):
            if lettre not in " .":
                formes.setdefault(lettre, set()).add((x, y))
    return formes


def ascii(texte, couleurs):
    d = Dessin()
    for lettre, pixels in carte(texte).items():
        d.points(couleurs[lettre], *pixels)
    return d


def diagonale(x, y):
    """a : distance le long du manche, b : écart de part et d'autre."""
    return x + (15 - y), x - (15 - y)


# ─── Marteaux ───────────────────────────────────────────────────────────

def marteau(metal, manche, largeur, epaisseur, incrustation=None):
    d = Dessin().manche(manche, 0, 11)

    def tete(x, y):
        a, b = diagonale(x, y)
        return 22 - epaisseur <= a <= 22 and abs(b) <= largeur

    d.forme(tete, metal)
    # Bandes qui serrent les deux faces du marteau
    for x in range(N):
        for y in range(N):
            a, b = diagonale(x, y)
            if tete(x, y) and abs(b) in (largeur - 3, largeur - 4) and 22 - epaisseur < a < 22:
                d.points(metal[1], (x, y))
            if tete(x, y) and b <= -largeur + 1 and a in (20, 21):
                d.points(metal[4], (x, y))
            if incrustation and abs(b) <= 1 and abs(a - (22 - epaisseur / 2)) <= 1.5:
                d.points(incrustation[3 if a > 22 - epaisseur / 2 else 2], (x, y))
    return d


# ─── Dessins à la main ──────────────────────────────────────────────────

PIOCHE = """
................
....0000000.....
...033333220....
....00aab2220...
.......0ab2220..
........0bb220..
.......hHabb220.
......hH.0ab20..
.....hH...0220..
....hH....0220..
...hH.....0220..
..hH......0120..
.hH........010..
hH..............
H...............
................
"""

HACHE = """
................
......0000......
.....033320.hM..
....03322220hM..
...0332222hM0...
...0322222M210..
..0322222hM2210.
..032222hM22210.
..02222hM011110.
..0122hM..0000..
...000M.........
.....hM.........
....hM..........
...hM...........
..hM............
..M.............
"""

HACHE_DOUBLE = """
....0000....hM..
...0333200.hM...
..033222220hM...
.03322222hM000..
.0322222hM22320.
.032222hM2222320
.022222M22222210
..0222hM22222210
..002hM222222210
....hM022222110.
...hM..0222110..
...M....00000...
..hM............
.hM.............
hM..............
M...............
"""

GRANDE_HOUE = """
................
...0000000000...
..033333332220..
..0322222222220.
...0111111hM120.
....00000hM0010.
........hM..0...
.......hM.......
......hM........
.....hM.........
....hM..........
...hM...........
..hM............
.hM.............
.M..............
................
"""

FAUX = """
......00000.....
....0033333000..
..00332222222hM.
.0332210000 hM10
032100....0hM.0.
0210......hM....
010......hM.....
00......hM......
.......hM.......
......hM........
.....hM.........
....hM..........
...hM...........
..hM............
.hM.............
.M..............
"""

LAME = """
.............000
............0340
...........03420
..........03420.
.........03420..
........03420...
.......03420....
..gg..03420.....
..gGg03420......
...gG3420.......
....gG20........
....hgGg........
...hM.gGg.......
..hM...gg.......
.pP.............
.PP.............
"""

LAME_DENTEE = """
.............000
...........00340
..........034420
.........034420.
........034420..
.......034420...
..gg..0344200...
..gGg0344200....
...gG344200.....
...0gG4200......
....0gG00.......
....hMgGg.......
...hM.ggg.......
.phM....g.......
pPP.............
.p..............
"""

CANNE = """
.............hM.
............hMf.
...........hM.f.
..........hM..f.
.........hM...f.
........hM....f.
.......hM.....f.
......hM......f.
.....hM.......f.
..0rhM........f.
..rRM........cC.
..hMr0.......cC.
.hM.0.......c...
hM..........cCc.
M............c..
................
"""

FIOLE = """
......kKK.......
......kKK.......
.....vvvvv......
......vWv.......
......vWv.......
.....vW.Vv......
....vW...Vv.....
...vW3222.Vv....
...v32222211v...
..vW32222211Vv..
..vW32242211Vv..
..v322222211Vv..
..vV22222111vv..
...vV211111vv...
....vvvvvvvv....
................
"""

MALLETTE = """
................
................
.....00000......
....0.....0.....
....0.....0.....
.00000000000000.
.0333333333332 0
.0322222222221 0
.0111mMMm11111 0
.0000mWWm000000.
.0322mMMm22221 0
.0322222222221 0
.0322222222221 0
.0111111111111 0
.00000000000000.
................
"""

TOTEM = """
......0000......
.....034430.....
....03422430....
....03e22e30....
.....032230.....
..00..0330..00..
.03300444400330.
.032233ss332230.
..00323ss32300..
....032ss230....
....03222230....
.....032230.....
.....032230.....
......0220......
......0110......
.......00.......
"""


FOCUS = """
................
.......00.......
......0340......
.....034420.....
.....034220.....
....03442220....
....03422210....
.g..03422210..g.
.gG.03222210.Gg.
..gG032221 0Gg..
...gG0221 0Gg...
....gG0110Gg....
.....gG00Gg.....
......gGGg......
.......gg.......
................
"""


def outil(texte, metal, manche, **extra):
    couleurs = {str(i): metal[i] for i in range(5)}
    couleurs |= {"h": manche[3], "H": manche[1], "M": manche[1], "m": manche[2], "a": metal[1], "b": metal[1]}
    return ascii(texte, couleurs | extra)


def lame(texte, metal, garde, manche, pommeau):
    return outil(texte, metal, manche, g=garde[1], G=garde[3], p=pommeau[1], P=pommeau[3])


def canne(bois, moulinet, flotteur, jetee=False):
    texte = CANNE
    if jetee:  # Ligne lancée : plus de fil ni de flotteur sur l'objet
        texte = "".join("." if c in "fcC" else c for c in texte)
    return ascii(texte, {"h": bois[3], "M": bois[1], "f": "#d8d8e0", "0": moulinet[0], "r": moulinet[1],
                         "R": moulinet[3], "c": flotteur[1], "C": flotteur[3]})


def fiole(liquide, bouchon):
    d = ascii(FIOLE, {"k": bouchon[3], "K": bouchon[1], "v": VERRE[0], "W": VERRE[4], "V": VERRE[1],
                      "1": liquide[1], "2": liquide[2], "3": liquide[3], "4": liquide[4]})
    return d


def mallette(cuir, metal):
    return ascii(MALLETTE.replace(" 0", "0."), {str(i): cuir[i] for i in range(5)}
                 | {"m": metal[1], "M": metal[3], "W": metal[4]})


def tout():
    return {
        "marteau_fer": marteau(FER, BOIS, 6, 6),
        "marteau_diamant": marteau(DIAMANT, BLAZE, 7, 7, OR),
        "marteau_netherite": marteau(NETHERITE, BLAZE, 8, 9, BRAISE),
        "pioche_fournaise": outil(PIOCHE, DIAMANT, BOIS, a=BRAISE[2], b=BRAISE[3]),
        "grande_houe": outil(GRANDE_HOUE, FER, BOIS),
        "faux_royale": outil(FAUX, DIAMANT, BLAZE),
        "hache_abattage": outil(HACHE, FER, BOIS),
        "hache_geant": outil(HACHE_DOUBLE, DIAMANT, BLAZE),
        "canne_marin": canne(BOIS, FER, SANG),
        "canne_marin_jetee": canne(BOIS, FER, SANG, True),
        "canne_abysses": canne(OMBRE, NACRE, AME),
        "canne_abysses_jetee": canne(OMBRE, NACRE, AME, True),
        "kit_reparation": mallette(CUIR, FER),
        "kit_maitre": mallette(OMBRE, OR),
        "lame_chasseur": lame(LAME, FER, OS, BOIS, OS),
        "lame_traqueur": lame(LAME_DENTEE, DIAMANT, SANG, BLAZE, SANG),
        "elixir_vie": fiole(SANG, BOIS),
        "elixir_mineur": fiole(AMBRE, BOIS),
        "elixir_ombre": fiole(OMBRE, BOIS),
        "focus_ame": ascii(FOCUS.replace(" 0", "0."), {str(i): AME[i] for i in range(5)} | {"g": OR[1], "G": OR[3]}),
        "totem_ame": ascii(TOTEM, {str(i): OMBRE[i] for i in range(5)} | {"e": AME[4], "s": AME[3]}),
    }


def planche(chemin):
    images = tout()
    feuille = Image.new("RGBA", (6 * 180, 4 * 180), (139, 139, 139, 255))
    for i, d in enumerate(images.values()):
        feuille.alpha_composite(d.image.resize((160, 160), Image.NEAREST), (i % 6 * 180 + 10, i // 6 * 180 + 10))
    feuille.convert("RGB").save(chemin)
