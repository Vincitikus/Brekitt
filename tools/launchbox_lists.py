#!/usr/bin/env python3
"""Writes the lists in app/src/main/assets/launchbox: which pictures each game has.

They come from the public list of the LaunchBox Games Database (https://gamesdb.launchbox-app.com/Metadata.zip,
about 100 MB, new every day). Only names are kept, as hashes, and the addresses of pictures. The pictures themselves
are downloaded by the app when they are looked at.

Usage: python3 tools/launchbox_lists.py Metadata.zip

A list has, all numbers with the highest byte first:
  1 byte: how many regions; each: 1 byte length, name
  then for each game: 1 byte: how many names; each: 8 bytes, see key(); 1 byte: how many pictures; each:
  1 byte: region, plus 128 for a picture made by a fan; 1 byte: file type, plus 8 times the kind (see KINDS), plus 128 for a name that starts with "r2_"; 16 bytes: the picture's UUID
"""
import re
import sys
import unicodedata
import uuid
import xml.etree.ElementTree as ElementTree
import zipfile
from collections import defaultdict
from pathlib import Path

LISTS = Path(__file__).resolve().parent.parent / "app/src/main/assets/launchbox"
TYPES = ["png", "jpg", "jpeg", "webp", "gif"]
# What a picture shows. The names of LaunchBox's types for each; "Fanart - " before one says that a fan made it.
THING, CASE, LOGO, BACKGROUND, COVER = range(5)
KINDS = {
    "Cart - Front": THING, "Disc": THING, "Box - 3D": CASE, "Clear Logo": LOGO, "Box - Front": COVER, "Box - Front - Reconstructed": COVER,
}
# One picture for each part of the world is enough, except of the thing itself.
PARTS = {"North America": "America", "United States": "America", "Canada": "America", "World": "America", "Japan": "Japan", "": "America"}
# On these only the disc is what the game came on. Elsewhere "Disc" is a floppy disk, and a cartridge or tape is better.
DISC_ONLY = {
    "Nintendo GameCube", "Nintendo Wii", "Nintendo Wii U", "Sony Playstation", "Sony Playstation 2", "Sony Playstation 3", "Sony Playstation 4", "Sony PSP",
    "Sony PSP Minis", "Sega CD", "Sega CD 32X", "Sega Saturn", "Sega Dreamcast", "Sega Triforce", "Microsoft Xbox", "Microsoft Xbox 360", "Atari Jaguar CD",
    "NEC TurboGrafx-CD", "NEC PC-FX", "SNK Neo Geo CD", "3DO Interactive Multiplayer", "Philips CD-i", "Mattel HyperScan", "Commodore Amiga CD32",
    "Commodore CDTV", "Fujitsu FM Towns Marty", "Nuon", "MS-DOS", "Windows", "Windows 3.X", "ScummVM", "OpenBOR", "Apple Mac OS",
}
# Their boxes come in all shapes, so only the disc is shown.
NO_CASE = {"MS-DOS", "Windows", "Windows 3.X", "ScummVM", "OpenBOR", "Apple Mac OS"}
CARTRIDGE_ONLY = {
    "Nintendo Entertainment System", "Super Nintendo Entertainment System", "Nintendo Satellaview", "Nintendo 64", "Nintendo 64DD", "Nintendo Switch",
    "Nintendo Switch 2", "Nintendo Game Boy", "Nintendo Game Boy Color", "Nintendo Game Boy Advance", "Nintendo DS", "Nintendo 3DS", "Sony Playstation Vita",
    "Sega Genesis", "Atari 2600", "Atari 7800", "Atari Jaguar", "Mattel Intellivision", "Watara Supervision", "Nintendo Game & Watch",
}


def words(text: str) -> str:
    """The same as GameName.words in the app."""
    text = re.sub("[™®©℠]", " ", text)
    text = "".join(c for c in unicodedata.normalize("NFD", text) if unicodedata.category(c) != "Mn").lower()
    text = re.sub("['’`]", "", text.replace("&", " and ").replace("+", " + "))
    return " ".join("".join(c if c == "+" or unicodedata.category(c)[0] in "LN" else " " for c in text).split())


def key(name: str) -> int:
    """The same as LaunchBox.key in the app: FNV-1a over the name's words without spaces and a leading "the"."""
    moved = re.match(r"^(.*), (The|A|An)( - .*)?$", name)
    if moved:
        name = f"{moved[2]} {moved[1]}{moved[3] or ''}"
    value = 0xCBF29CE484222325
    for byte in words(name).removeprefix("the ").replace(" ", "").encode():
        value = (value ^ byte) * 0x100000001B3 & 0xFFFFFFFFFFFFFFFF
    return value


def file_name(platform: str) -> str:
    return re.sub("[^a-z0-9]+", "-", platform.lower().replace("+", " plus")).strip("-") + ".bin"


def rank(platform: str, kind: str) -> int | None:
    """Null for a picture that is not needed, else its place among those of the same kind: 0 for what the platform's games mostly came on."""
    if kind == "Box - 3D":
        return 0 if platform in DISC_ONLY - NO_CASE else None
    if kind == "Cart - Front":
        return None if platform in DISC_ONLY else 0
    if kind == "Disc":
        return None if platform in CARTRIDGE_ONLY else 0 if platform in DISC_ONLY else 1
    return 0


def kind_of(name: str) -> tuple[bool, str, int] | None:
    """Whether a fan made it, LaunchBox's name for the type without that, and which of KINDS it is."""
    if name == "Fanart - Background":
        return False, name, BACKGROUND
    plain = name.removeprefix("Fanart - ")
    return (plain != name or plain.endswith("Reconstructed"), plain, KINDS[plain]) if plain in KINDS else None


def main(dump: str) -> None:
    wanted = {p for line in (LISTS / "consoles.txt").read_text().splitlines() if "=" in line and line[0] != "#" for p in line.split("=")[1].split("|")}
    games, names, pictures = {}, defaultdict(list), defaultdict(list)
    with zipfile.ZipFile(dump) as archive, archive.open("Metadata.xml") as xml:
        for _, e in ElementTree.iterparse(xml):
            if e.tag == "Game":
                if (platform := e.findtext("Platform")) in wanted:
                    games[e.findtext("DatabaseID")] = platform
                    names[e.findtext("DatabaseID")].insert(0, e.findtext("Name") or "")
            elif e.tag == "GameAlternateName":
                names[e.findtext("DatabaseID")].append(e.findtext("AlternateName") or "")
            elif e.tag == "GameImage":
                if kind := kind_of(e.findtext("Type") or ""):
                    pictures[e.findtext("DatabaseID")].append((*kind, e.findtext("Region") or "", e.findtext("FileName") or ""))
            else:
                continue
            e.clear()
    out = defaultdict(list)
    for game, platform in games.items():
        best = {}
        for fan, name, kind, region, file in sorted(pictures[game], key=lambda p: (p[1] != "Cart - Front", p[0], p[3] == "", not p[4].endswith(".png"))):
            stem, _, ending = file.lower().rpartition(".")
            moved = stem.startswith("r2_")
            stem = stem.removeprefix("r2_")
            place = rank(platform, name)
            if place is None or ending not in TYPES or not re.fullmatch("[0-9a-f-]{36}", stem):
                continue
            # A background has no region, and a second logo or cover is only of use where the game looked different.
            where = (fan, region) if kind in (THING, CASE) else "" if kind == BACKGROUND else PARTS.get(region, "Europe")
            best.setdefault((kind, where, place), (region, fan, TYPES.index(ending) + 8 * kind + 128 * moved, uuid.UUID(stem).bytes, kind, place))
        # A disk is only shown where the game has no cartridge or tape at all.
        first = min((p[5] for p in best.values() if p[4] == THING), default=0)
        kept = [p for p in best.values() if p[4] != THING or p[5] == first]
        keys = sorted({key(n) for n in names[game] if words(n)})
        if kept and keys:
            out[platform].append((keys[:255], kept[:255]))
    for old in LISTS.glob("*.bin"):
        old.unlink()
    for platform, rows in sorted(out.items()):
        regions = sorted({p[0] for _, kept in rows for p in kept})
        assert len(regions) < 128
        data = bytearray([len(regions)])
        for region in regions:
            data += bytes([len(region.encode())]) + region.encode()
        for keys, kept in sorted(rows, key=lambda row: row[0]):
            data += bytes([len(keys)]) + b"".join(k.to_bytes(8, "big") for k in keys) + bytes([len(kept)])
            for region, fan, ending, picture, *_ in kept:
                data += bytes([regions.index(region) + 128 * fan, ending]) + picture
        (LISTS / file_name(platform)).write_bytes(data)
    for platform in sorted(wanted - out.keys()):
        print("Nothing for", platform)
    print(sum(map(len, out.values())), "games,", sum(f.stat().st_size for f in LISTS.glob("*.bin")), "bytes")


if __name__ == "__main__":
    main(sys.argv[1])
