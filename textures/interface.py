"""Dessine l'interface : icônes de texte, barre d'âme, fonds de menu, logo. Tout est original."""
from PIL import Image, ImageDraw

from dessin import rgb

# Une lettre par couleur, la même dans toutes les icônes
C = {
    "0": "#120c1c", "w": "#ffffff", "g": "#b8b8c4", "G": "#6c6c7c", "y": "#ffdc5c", "Y": "#c98a14", "o": "#fff3a8",
    "r": "#e8304a", "R": "#8f1230", "p": "#ff8fa0", "t": "#5be3df", "T": "#16a7b0", "c": "#dcfffb", "v": "#a874e8",
    "V": "#533390", "e": "#4fc45a", "E": "#1f7a30", "b": "#a5743c", "B": "#5a3a1a", "f": "#f0b48c", "F": "#c07c54",
    "n": "#2a2440", "a": "#ff8a1f", "A": "#b43a08", "l": "#6aa9ff", "L": "#2c5fb8",
}

ICONES = {
    "ARGENT": "..YYYY..|.YyooyY.|YyoYYyyY|YyoYyyyY|YyyyYoyY|YyyYYoyY|.YyyyyY.|..YYYY..",
    "AME": "...t....|..tt..t.|..tTt.t.|.tTcTtt.|.tcccTt.|.tcwcTt.|.TtccTT.|..TTTT..",
    "COEUR": ".RR..RR.|RprRRrrR|RprrrrrR|RrrrrrrR|.RrrrrR.|..RrrR..|...RR...|........",
    "EPEE": "......Gw|.....Gwg|....GwgG|B..GwgG.|bBGwgG..|.bbgG...|.BbB....|Bb.bB...",
    "CRANE": ".gwwwwg.|gwwwwwwg|w00ww00w|w00ww00w|gwww0wwg|.gwwwwg.|.g0g0gg.|.g.g.g..",
    "CLAN": "Brrr....|bprrrrr.|brrwwrrr|brrwwrrr|brrrrrR.|bRRR....|b.......|B.......",
    "LUNE": "..Rrrr..|.RrrR...|RrrR....|RrrR....|RrrR....|RrrrR..R|.RrrrrR.|..RRRR..",
    "LARGAGE": ".tttttt.|tcttctct|t.t..t.t|.t.tt.t.|..BBBB..|..BbbB..|..BbbB..|..BBBB..",
    "BOUCLIER": "LLLLLLLL|LlllwllL|LlllwllL|LlwwwwwL|LlllwllL|.LllwlL.|..LllL..|...LL...",
    "PRIME": "..rrrr..|.rwwwwr.|rwwrrwwr|rwrRRrwr|rwrRRrwr|rwwrrwwr|.rwwwwr.|..rrrr..",
    "ECLAIR": "....yy..|...yoY..|..yoY...|.yooyyY.|..YYoy..|...yoY..|..yY....|..Y.....",
    "CHANCE": "..EEEE..|..EeeE..|EEEeeEEE|EeeweeeE|EeeeeeeE|EEEeeEEE|..EeeE..|..EEEE..",
    "HUMAIN": ".BBBBBB.|BBBBBBBB|BffffffB|fwLffLwf|ffffffff|ffFFFFff|ffffffff|.ffffff.",
    "CREEPER": "e..e..e.|.e.ee.e.|..ewwe..|eewwwwee|.ewwwwe.|..ewwe..|.e.ee.e.|e..e..e.",
    "ZOMBIE": ".e.e.e..|.e.e.e.e|.e.e.e.e|.eeeee.e|.eEeeeee|.eeeEee.|..eeee..|..BbbB..",
    "ENDER": "..VVVV..|.VvvvvV.|VvwwvvvV|VvwvvvnV|VvvvvnnV|VvvvnnvV|.VvvvvV.|..VVVV..",
    "BLAZE": "...a....|..aa..a.|.aAa.aa.|.ayaaya.|aayyyaaa|ayyoyyaA|.ayooya.|..AAAA..",
    "PHANTOM": "L......L|lL....Ll|llLLLLll|LlLllLlL|.LeLLeL.|..LllL..|...LL...|........",
    "ADMIN": "........|y..yy..y|yy.yy.yy|yoyooyoy|yoooooyy|YyrytyrY|YYYYYYYY|........",
    "MODERATEUR": "..GGGGG.|..GwggG.|..GGgGG.|....b...|...bB...|..bB....|.bB.....|bB......",
    "GUIDE": "........|.LLL.LLL|LwwLLwwL|LgwLLwgL|LwwLLwwL|LgwLLwgL|LLLwwLLL|...LL...",
}

NUIT, PIERRE, BORD, VIF, PALE = "#1a1228", "#2a1d40", "#4b2f78", "#8459c9", "#cda8ff"


def icone(nom):
    lignes = ICONES[nom].split("|")
    if len(lignes) != 8 or any(len(l) != 8 for l in lignes):
        raise SystemExit(f"Icône mal dessinée : {nom}")
    image = Image.new("RGBA", (8, 8))
    for y, ligne in enumerate(lignes):
        for x, lettre in enumerate(ligne):
            if lettre != ".":
                image.putpixel((x, y), rgb(C[lettre]))
    return image


# ─── Barre d'âme ────────────────────────────────────────────────────────

LARGEUR, HAUTEUR, CRANS = 122, 9, 60
AME = ["#dcfffb", "#5be3df", "#16a7b0", "#0b6470"]
PLEIN = ["#fff7b8", "#ffdc5c", "#e6b12a", "#b57a12"]


def barre(cran):
    """Une jauge entière par niveau : 0 vide, 60 pleine et dorée. Pour Java."""
    d = Image.new("RGBA", (LARGEUR, HAUTEUR))
    p = ImageDraw.Draw(d)
    or_ = cran == CRANS
    p.rectangle((1, 0, LARGEUR - 2, HAUTEUR - 1), fill=rgb(NUIT))
    p.rectangle((0, 1, LARGEUR - 1, HAUTEUR - 2), fill=rgb(NUIT))
    p.rectangle((1, 1, LARGEUR - 2, HAUTEUR - 2), fill=rgb("#b57a12" if or_ else BORD))
    p.line((2, 1, LARGEUR - 3, 1), fill=rgb("#ffdc5c" if or_ else VIF))
    p.rectangle((2, 2, LARGEUR - 3, HAUTEUR - 3), fill=rgb("#120c1c"))
    tons = PLEIN if or_ else AME
    fin = 1 + cran * (LARGEUR - 4) // CRANS
    for x in range(2, fin + 1):
        for y, ton in zip(range(2, HAUTEUR - 2), (0, 1, 1, 2, 3)):
            # Une ondulation, comme une flamme couchée
            if y == 4 and (x // 3) % 4 == 0:
                ton = 2
            d.putpixel((x, y), rgb(tons[ton]))
    if 2 < fin < LARGEUR - 3:
        for y in range(2, HAUTEUR - 2):
            d.putpixel((fin, y), rgb("#ffffff"))
    for x in range(2 + (LARGEUR - 4) // 10, LARGEUR - 3, (LARGEUR - 4) // 10):
        d.putpixel((x, HAUTEUR - 3), rgb(NUIT))
        d.putpixel((x, HAUTEUR - 4), rgb(NUIT))
    return d


def segment(quart, plein=False):
    """Un dixième de jauge pour Bedrock, qui place mal les grandes images dans le texte."""
    d = Image.new("RGBA", (16, 16))
    p = ImageDraw.Draw(d)
    p.rectangle((0, 2, 15, 13), fill=rgb(NUIT))
    p.rectangle((0, 3, 15, 12), fill=rgb("#b57a12" if plein else BORD))
    p.rectangle((1, 4, 14, 11), fill=rgb("#120c1c"))
    tons = PLEIN if plein else AME
    for x in range(1, 1 + 14 * quart // 4):
        for y, ton in zip(range(4, 12), (0, 0, 1, 1, 1, 2, 2, 3)):
            d.putpixel((x, y), rgb(tons[ton]))
    return d


# ─── Fonds de menu ──────────────────────────────────────────────────────

def case(p, x, y, fond, ombre, lumiere):
    p.rectangle((x, y, x + 17, y + 17), fill=rgb(fond))
    p.line((x, y, x + 17, y), fill=rgb(ombre))
    p.line((x, y, x, y + 17), fill=rgb(ombre))
    p.line((x, y + 17, x + 17, y + 17), fill=rgb(lumiere))
    p.line((x + 17, y, x + 17, y + 17), fill=rgb(lumiere))


def fond(rangs):
    """Recouvre exactement le coffre de Minecraft : 176 de large, 114 + 18 par rangée."""
    hauteur = 114 + 18 * rangs
    d = Image.new("RGBA", (176, hauteur), rgb(PIERRE))
    p = ImageDraw.Draw(d)
    # Pierre taillée : des joints à peine visibles
    for y in range(0, hauteur, 12):
        p.line((0, y, 175, y), fill=rgb("#251938"))
        for x in range(12 if y // 12 % 2 else 0, 176, 24):
            p.line((x, y, x, y + 11), fill=rgb("#251938"))
    for i, ton in enumerate((NUIT, BORD, VIF, BORD, NUIT)):
        p.rectangle((i, i, 175 - i, hauteur - 1 - i), outline=rgb(ton))
    # Bandeau du titre
    p.rectangle((5, 5, 170, 15), fill=rgb("#38245c"))
    p.line((5, 16, 170, 16), fill=rgb(VIF))
    for x in range(150, 168, 6):
        p.polygon([(x, 10), (x + 2, 8), (x + 4, 10), (x + 2, 12)], fill=rgb(VIF))
        d.putpixel((x + 2, 9), rgb(PALE))
    # Éclats d'âme dans les coins
    for x, y in ((2, 2), (173, 2), (2, hauteur - 3), (173, hauteur - 3)):
        p.rectangle((x - 1, y - 1, x + 1, y + 1), fill=rgb("#16a7b0"))
        d.putpixel((x, y), rgb("#dcfffb"))
    for r in range(rangs):
        for c in range(9):
            case(p, 7 + 18 * c, 17 + 18 * r, "#1f1530", "#150e22", BORD)
    # Bandeau clair : Minecraft y écrit « Inventaire » en gris foncé
    haut = 17 + 18 * rangs + 2
    p.rectangle((5, haut, 170, haut + 10), fill=rgb("#9a84bd"))
    p.line((5, haut, 170, haut), fill=rgb(PALE))
    base = 102 + (rangs - 4) * 18
    for r in range(3):
        for c in range(9):
            case(p, 7 + 18 * c, base + 18 * r, "#3a2a56", "#22173a", "#6b4a9e")
    for c in range(9):
        case(p, 7 + 18 * c, base + 58, "#3a2a56", "#22173a", "#6b4a9e")
    return d


def tuile():
    """Remplace la vitre violette des menus sur Bedrock."""
    d = Image.new("RGBA", (16, 16), rgb(PIERRE))
    p = ImageDraw.Draw(d)
    p.rectangle((0, 0, 15, 15), outline=rgb(BORD))
    p.polygon([(8, 4), (11, 8), (8, 12), (5, 8)], fill=rgb(BORD))
    p.polygon([(8, 6), (9, 8), (8, 10), (7, 8)], fill=rgb(VIF))
    return d


# ─── Logo ───────────────────────────────────────────────────────────────

LETTRES = {
    "S": ".####|##...|.###.|...##|####.", "I": "####|.##.|.##.|.##.|####", "F": "#####|##...|####.|##...|##...",
    "T": "######|..##..|..##..|..##..|..##..", "M": "##...##|###.###|#######|##.#.##|##...##",
    "P": "####.|##.##|####.|##...|##...",
}


def logo():
    """256 x 64. « Sift » en cyan, « SMP » en violet."""
    mots = [("SIFT", ("#dcfffb", "#5be3df", "#16a7b0")), ("SMP", ("#f0dcff", "#cda8ff", "#8459c9"))]
    grille, x = {}, 0
    for mot, tons in mots:
        for lettre in mot:
            lignes = LETTRES[lettre].split("|")
            for y, ligne in enumerate(lignes):
                for dx, pixel in enumerate(ligne):
                    if pixel == "#":
                        grille[(x + dx, y)] = tons[0 if y == 0 else 1 if y < 3 else 2]
            x += len(lignes[0]) + 1
        x += 1
    largeur = x - 2
    pas = min(248 // largeur, 9)
    d = Image.new("RGBA", (256, 64))
    p = ImageDraw.Draw(d)
    gauche, haut = (256 - largeur * pas) // 2, (64 - 5 * pas) // 2
    for ecart, couleur in ((3, NUIT), (0, None)):
        for (gx, gy), ton in grille.items():
            x0, y0 = gauche + gx * pas, haut + gy * pas
            if couleur:
                p.rectangle((x0 - ecart, y0 - ecart, x0 + pas - 1 + ecart, y0 + pas - 1 + ecart + 3), fill=rgb(couleur))
            else:
                p.rectangle((x0, y0, x0 + pas - 1, y0 + pas - 1), fill=rgb(ton))
    return d


def icone_serveur():
    """64 x 64, dans la liste des serveurs : une flamme d'âme dans un cadre de pierre."""
    d = Image.new("RGBA", (16, 16), rgb(PIERRE))
    p = ImageDraw.Draw(d)
    p.rectangle((0, 0, 15, 15), outline=rgb(VIF))
    p.rectangle((1, 1, 14, 14), outline=rgb(NUIT))
    flamme = icone("AME").resize((8, 8), 0)
    grande = Image.new("RGBA", (64, 64))
    grande.paste(d.resize((64, 64), 0))
    f = flamme.resize((40, 40), 0)
    grande.paste(f, (12, 11), f)
    return grande


def planche(chemin):
    """Aperçu de l'interface, pour vérifier à l'oeil."""
    d = Image.new("RGBA", (760, 560), rgb("#5a5a66"))
    d.paste(fond(6), (8, 8))
    d.paste(fond(3), (200, 8))
    for i, nom in enumerate(ICONES):
        x = icone(nom).resize((32, 32), 0)
        d.paste(x, (390 + i % 9 * 40, 8 + i // 9 * 40), x)
    for i, cran in enumerate((0, 12, 33, 59, 60)):
        x = barre(cran).resize((LARGEUR * 2, HAUTEUR * 2), 0)
        d.paste(x, (390, 140 + i * 26), x)
    for i in range(10):
        x = segment(4 if i < 6 else 2 if i == 6 else 0).resize((24, 24), 0)
        d.paste(x, (390 + i * 24, 275), x)
    x = logo()
    d.paste(x, (390, 310), x)
    d.paste(icone_serveur(), (670, 310))
    x = tuile().resize((64, 64), 0)
    d.paste(x, (670, 390))
    d.save(chemin)
