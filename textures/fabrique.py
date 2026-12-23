#!/usr/bin/env python3
"""Fabrique les packs de textures Java et Bedrock, et la correspondance des objets pour Geyser.

    pip install pillow && python3 textures/fabrique.py

Fichiers produits, à enregistrer dans git :
  packs/SiftSMP-<empreinte>.zip                      pack Java, téléchargé par les joueurs depuis GitHub
  plugins-src/SmpCore/src/main/resources/pack.properties   son adresse et son empreinte, lues par SmpCore
  config/plugins/Geyser-Spigot/packs/SiftSMP.mcpack  pack Bedrock, envoyé par Geyser
  config/plugins/Geyser-Spigot/custom_mappings/siftsmp.json
  config/server-icon.png                             icône dans la liste des serveurs
"""
import hashlib
import io
import json
import re
import zipfile
from pathlib import Path

from PIL import Image

import dessin
import interface

RACINE = Path(__file__).resolve().parent.parent
RESSOURCES = RACINE / "plugins-src/SmpCore/src/main/resources"
GEYSER = RACINE / "config/plugins/Geyser-Spigot"
SOURCE = RACINE / "plugins-src/SmpCore/src/main/java/fr/runehollow/smp/job/CustomItem.java"
GLYPHES = SOURCE.parent.parent / "look/Glyph.java"
DEPOT = "https://raw.githubusercontent.com/newtom88/SiftSMP/main/packs/"


def objets():
    """clé -> (nom affiché, objet Minecraft), lu dans CustomItem.java pour ne jamais se désaccorder."""
    trouves = {cle.lower(): (nom, base.lower()) for cle, nom, base in
               re.findall(r'^    ([A-Z_]+)\("([^"]+)", "([A-Z_]+)",', SOURCE.read_text(), re.M)}
    trouves["focus_ame"] = ("Focus d'âme", "amethyst_shard")
    trouves["totem_ame"] = ("Totem d'âme", "ominous_trial_key")
    # Le cadre des menus : invisible sur Java, où le fond est dessiné ; une tuile sur Bedrock.
    trouves["cadre"] = ("Cadre", "purple_stained_glass_pane")
    return trouves


def glyphes():
    """nom -> code du caractère, lu dans Glyph.java."""
    return {nom: int(code, 16) for nom, code in
            re.findall(r"^    ([A-Z_]+)\('\\u([0-9A-F]{4})'", GLYPHES.read_text(), re.M)}


def bases(base):
    """Un outil en diamant garde son identité s'il passe en netherite."""
    return [base, base.replace("diamond_", "netherite_")] if base.startswith("diamond_") else [base]


def tenu(base):
    return base == "fishing_rod" or base.endswith(("_pickaxe", "_axe", "_hoe", "_sword"))


def compresse(fichiers):
    """Zip identique à chaque fabrication, sinon l'empreinte changerait sans raison."""
    tampon = io.BytesIO()
    with zipfile.ZipFile(tampon, "w", zipfile.ZIP_DEFLATED) as z:
        for nom in sorted(fichiers):
            contenu = fichiers[nom]
            if not isinstance(contenu, bytes):
                contenu = json.dumps(contenu, ensure_ascii=False, indent=1, sort_keys=True).encode()
            z.writestr(zipfile.ZipInfo(nom, (2026, 1, 1, 0, 0, 0)), contenu, zipfile.ZIP_DEFLATED)
    return tampon.getvalue()


def png(image):
    tampon = io.BytesIO()
    image.save(tampon, "PNG")
    return tampon.getvalue()


def modele(nom):
    return {"type": "minecraft:model", "model": nom}


def police():
    """Caractères ajoutés à la police de Minecraft. Les mêmes codes sont dans PackFont.java."""
    codes = glyphes()
    planche = Image.new("RGBA", (128, 24))
    lignes = [["\0"] * 16 for _ in range(3)]
    for nom, code in codes.items():
        x, y = code & 15, (code >> 4) & 15
        planche.paste(interface.icone(nom), (x * 8, y * 8))
        lignes[y][x] = chr(code)
    niveaux = interface.CRANS + 1
    jauge = Image.new("RGBA", (interface.LARGEUR, interface.HAUTEUR * niveaux))
    for cran in range(niveaux):
        jauge.paste(interface.barre(cran), (0, cran * interface.HAUTEUR))

    def image(fichier, hauteur, montee, caracteres):
        return {"type": "bitmap", "file": f"siftsmp:font/{fichier}.png", "height": hauteur, "ascent": montee, "chars": caracteres}

    fichiers = {"assets/siftsmp/textures/font/icones.png": png(planche),
                "assets/siftsmp/textures/font/ame.png": png(jauge),
                "assets/siftsmp/textures/font/logo.png": png(interface.logo())}
    sources = [{"type": "space", "advances": {"\ue3d0": -8, "\ue3d1": -169}},
               image("icones", 8, 7, ["".join(l) for l in lignes]),
               image("ame", interface.HAUTEUR, 8, [chr(0xE300 + cran) for cran in range(niveaux)]),
               image("logo", 16, 12, ["\ue3f0"])]
    # Deux tailles pour la même image : un titre à l'écran est agrandi quatre fois par le jeu.
    sources.append(image("logo", 32, 8, ["\ue3f1"]))
    for rangs in range(3, 7):
        fichiers[f"assets/siftsmp/textures/font/menu_{rangs}.png"] = png(interface.fond(rangs))
        # 13 : la première ligne de l'image tombe sur le bord haut du coffre.
        sources.append(image(f"menu_{rangs}", 114 + 18 * rangs, 13, [chr(0xE3E0 + rangs)]))
    fichiers["assets/minecraft/font/default.json"] = {"providers": sources}
    return fichiers


def page_bedrock():
    """Une page de 256 caractères : le premier chiffre est la ligne, le second la colonne."""
    page = Image.new("RGBA", (256, 256))
    cases = {code & 255: interface.icone(nom).resize((16, 16), 0) for nom, code in glyphes().items()}
    cases |= {0x40 + quart: interface.segment(quart) for quart in range(5)}
    cases[0x45] = interface.segment(4, True)
    for case, image in cases.items():
        page.paste(image, ((case & 15) * 16, (case >> 4) * 16))
    return page


def java(liste, images):
    fichiers = {
        "pack.png": png(images["totem_ame"].image.resize((128, 128), 0)),
        # 88 et plus : Minecraft 26.x. Les clients plus récents l'acceptent aussi.
        "pack.mcmeta": {"pack": {"description": "SiftSMP", "min_format": 88, "max_format": 9999}},
    }
    fichiers |= police()
    for nom, d in images.items():
        if nom == "cadre":
            continue
        fichiers[f"assets/siftsmp/textures/item/{nom}.png"] = png(d.image)
        base = liste[nom.removesuffix("_jetee")][1]
        parent = "handheld_rod" if base == "fishing_rod" else "handheld" if tenu(base) else "generated"
        fichiers[f"assets/siftsmp/models/item/{nom}.json"] = {
            "parent": f"minecraft:item/{parent}", "textures": {"layer0": f"siftsmp:item/{nom}"}}

    cas = {}
    for cle, (_, base) in liste.items():
        dessine = {"type": "minecraft:empty"} if cle == "cadre" else modele(f"siftsmp:item/{cle}")
        if base == "fishing_rod":
            dessine = {"type": "minecraft:condition", "property": "minecraft:fishing_rod/cast",
                       "on_true": modele(f"siftsmp:item/{cle}_jetee"), "on_false": dessine}
        for b in bases(base):
            cas.setdefault(b, []).append({"when": cle, "model": dessine})
    for base, choix in cas.items():
        # Les définitions d'origine de Minecraft : l'objet ordinaire garde son apparence.
        normal = modele(f"minecraft:item/{base}")
        if base == "fishing_rod":
            normal = {"type": "minecraft:condition", "property": "minecraft:fishing_rod/cast",
                      "on_true": modele("minecraft:item/fishing_rod_cast"), "on_false": normal}
        elif base == "potion":
            normal["tints"] = [{"type": "minecraft:potion", "default": -13083194}]
        fichiers[f"assets/minecraft/items/{base}.json"] = {"model": {
            "type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
            "cases": choix, "fallback": normal}}
    return compresse(fichiers)


def bedrock(liste, images):
    images = {nom: d for nom, d in images.items() if not nom.endswith("_jetee")}
    fichiers = {f"textures/items/siftsmp/{nom}.png": png(d.image) for nom, d in images.items()}
    fichiers["font/glyph_E2.png"] = png(page_bedrock())
    fichiers["textures/item_texture.json"] = {
        "resource_pack_name": "siftsmp", "texture_name": "atlas.items",
        "texture_data": {f"siftsmp_{nom}": {"textures": f"textures/items/siftsmp/{nom}"} for nom in images}}
    fichiers["pack_icon.png"] = png(images["totem_ame"].image.resize((128, 128), 0))
    # La version suit le contenu : Bedrock ne retélécharge le pack que si elle change.
    empreinte = hashlib.sha1(compresse(fichiers)).digest()
    version = [1, empreinte[0], int.from_bytes(empreinte[1:3])]
    fichiers["manifest.json"] = {
        "format_version": 2,
        "header": {"name": "SiftSMP", "description": "Objets de SiftSMP", "version": version,
                   "uuid": "6f0f3c1e-5a0d-4d0b-9a55-7b1f0c9e2a61", "min_engine_version": [1, 21, 0]},
        "modules": [{"type": "resources", "version": version, "uuid": "b7a2d6c4-3e1f-4c58-8d2a-91c5e7f4a0d3"}]}
    return compresse(fichiers)


def correspondance(liste):
    items = {}
    for cle, (nom, base) in liste.items():
        for b in bases(base):
            items.setdefault(f"minecraft:{b}", []).append({
                "type": "definition",
                "model": f"minecraft:{b}",
                "bedrock_identifier": f"siftsmp:{cle}" + ("" if b == base else "_netherite"),
                "display_name": nom,
                "predicate": {"type": "match", "property": "custom_model_data", "value": cle},
                "bedrock_options": {"icon": f"siftsmp_{cle}", "display_handheld": tenu(base), "allow_offhand": True}})
    return {"format_version": 2, "items": items}


class Tuile:
    def __init__(self, image):
        self.image = image


def ecrit(chemin, contenu):
    chemin.parent.mkdir(parents=True, exist_ok=True)
    chemin.write_bytes(contenu)
    print(f"{chemin.relative_to(RACINE)} ({len(contenu)} octets)")


def main():
    liste, images = objets(), dessin.tout() | {"cadre": Tuile(interface.tuile())}
    manquants = set(liste) ^ {nom.removesuffix("_jetee") for nom in images}
    if manquants:
        raise SystemExit(f"Objets sans texture, ou textures sans objet : {sorted(manquants)}")
    pack = java(liste, images)
    empreinte = hashlib.sha1(pack).hexdigest()
    # Les anciens packs restent : un serveur pas encore mis à jour en a besoin.
    nom = f"SiftSMP-{empreinte[:10]}.zip"
    ecrit(RACINE / "packs" / nom, pack)
    ecrit(RESSOURCES / "pack.properties", f"url={DEPOT}{nom}\nsha1={empreinte}\n".encode())
    ecrit(GEYSER / "packs/SiftSMP.mcpack", bedrock(liste, images))
    ecrit(GEYSER / "custom_mappings/siftsmp.json",
          json.dumps(correspondance(liste), ensure_ascii=False, indent=2).encode())
    ecrit(RACINE / "config/server-icon.png", png(interface.icone_serveur()))
    dessin.planche(RACINE / "textures/apercu.png")
    interface.planche(RACINE / "textures/apercu-interface.png")


if __name__ == "__main__":
    main()
