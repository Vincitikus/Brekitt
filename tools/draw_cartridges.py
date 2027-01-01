#!/usr/bin/env python3
"""Draws the cartridges, tapes and disks that Retro Media, Orbit has no drawing of, in its style.

Writes an SVG per drawing into the folder given, and prints what goes into Cartridge.kt: the picture's width to
height and where its label is. The pictures in res/drawable-nodpi are these, 580 pixels on the long side, as WebP.
The shapes follow scans of the real things.
"""
import pathlib
import sys

CREAM = "#fff2d9"


def shade(name, stops):
    parts = "".join(f'<stop offset="{i / (len(stops) - 1)}" stop-color="{c}"/>' for i, c in enumerate(stops))
    return f'<linearGradient id="{name}" x2="0" y2="1">{parts}</linearGradient>'


def rect(x, y, w, h, r=0, fill="none", more=""):
    return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{fill}" {more}/>'


def drawing(w, h, shell, colors, edge, label, corner, details="", above=""):
    """A shell with light from above, the details on it, and the label. [above] lies over the label's art."""
    x, y, lw, lh = label
    frame = rect(x - 0.9, y - 0.9, lw + 1.8, lh + 1.8, corner + 0.9, "#181622", 'opacity="0.75"')
    body = (
        f'<defs>{shade("body", colors)}<clipPath id="shell"><path d="{shell}"/></clipPath></defs>'
        f'<path d="{shell}" fill="url(#body)" fill-rule="evenodd"/>'
        f'<g clip-path="url(#shell)"><path d="{shell}" fill="none" stroke="#fff" stroke-width="6" opacity="0.14"/>{details}</g>'
        f'<path d="{shell}" fill="none" stroke="{edge}" stroke-width="1.6"/>'
        f'{frame}{rect(x, y, lw, lh, corner, CREAM)}'
    )
    return w, h, label, corner, body, above


def box(w, h, r, e=0.8):
    """A rounded rectangle that leaves room for its edge."""
    a, b = w - e, h - e
    return f"M{e + r} {e}H{a - r}Q{a} {e} {a} {e + r}V{b - r}Q{a} {b} {a - r} {b}H{e + r}Q{e} {b} {e} {b - r}V{e + r}Q{e} {e} {e + r} {e}Z"


def ridges(x, y, w, n, gap, dark="#000", light="#fff"):
    return "".join(rect(x, y + i * gap, w, gap * 0.45, 0.3, dark, 'opacity="0.35"') + rect(x, y + i * gap + gap * 0.45, w, gap * 0.2, 0, light, 'opacity="0.14"') for i in range(n))


def circle(x, y, r, fill, more=""):
    return f'<circle cx="{x}" cy="{y}" r="{r}" fill="{fill}" {more}/>'


def tape():
    w, h = 100.4, 63.8
    screws = "".join(circle(x, y, 1.3, "#15161c") + f'<path d="M{x - .8} {y}h1.6M{x} {y - .8}v1.6" stroke="#6b7080" stroke-width=".35"/>' for x, y in ((3.6, 3.6), (96.8, 3.6), (3.6, 60.2), (96.8, 60.2)))
    foot = f'<path d="M20 63.8L23 50.6H77.4L80.4 63.8Z" fill="#fff" opacity=".1"/><path d="M20 63.8L23 50.6H77.4L80.4 63.8" fill="none" stroke="#000" stroke-width=".7" opacity=".55"/>'
    holes = "".join(circle(x, y, r, "#0c0d12") for x, y, r in ((31, 59.4, 1.7), (69.4, 59.4, 1.7), (40.5, 60.2, 1.2), (59.9, 60.2, 1.2)))
    hubs = ""
    for x in (28.9, 71.5):
        teeth = "".join(f'<rect x="{x - .7}" y="23.6" width="1.4" height="2.5" rx=".3" fill="#f1ecdf" transform="rotate({a} {x} 29)"/>' for a in range(0, 360, 60))
        hubs += circle(x, 29, 6.9, "#14151b") + circle(x, 29, 5.6, "#f1ecdf") + circle(x, 29, 4.2, "#14151b") + teeth
    window = (
        rect(18.4, 19.7, 63.6, 18.6, 9.3, "#23252f") + rect(18.4, 19.7, 63.6, 18.6, 9.3, "none", 'stroke="#000" stroke-width=".7" opacity=".6"')
        + rect(39.4, 23.6, 21.6, 10.8, 1, "#0d0e13") + '<path d="M39.4 23.6h5q4.5 5.4 0 10.8h-5z M61 23.6h-2q-2.5 5.4 0 10.8h2z" fill="#6a4331"/>'
        + '<path d="M40 24.2h20.4l-6 9.6h-14.4z" fill="#fff" opacity=".1"/>' + hubs
    )
    return drawing(w, h, box(w, h, 3), ["#4a4d5b", "#333541", "#23252e"], "#8a91a2", (6.2, 6.2, 88, 42), 1.6, screws + foot + holes, window)


def floppy525():
    w = h = 100
    hole = "M50 38.5a11.5 11.5 0 1 0 .01 0Z"
    outline = "M2.8.8H97.2Q99.2.8 99.2 2.8V17H96V23.5H99.2V97.2Q99.2 99.2 97.2 99.2H53.5L51.5 97.8H48.5L46.5 99.2H2.8Q.8 99.2.8 97.2V2.8Q.8.8 2.8.8Z"
    media = circle(50, 50, 13.6, "#4b3a33") + circle(50, 50, 12.4, "#87909f")
    slot = rect(45.4, 69, 9.2, 26, 4.6, "#4b3a33", 'stroke="#000" stroke-width=".8"')
    fold = '<path d="M4 3V97M96 26V97M4 96.5H44M56 96.5H96" stroke="#fff" stroke-width=".5" opacity=".18" fill="none"/>'
    index = circle(66.5, 54, 1.7, "#4b3a33", 'stroke="#000" stroke-width=".5"')
    return drawing(w, h, outline + hole, ["#34363f", "#25262e", "#191a20"], "#6d7382", (5, 4.5, 68, 24), 0.8, media + slot + fold + index)


def famicom_disk():
    w, h = 90, 101
    top = rect(37.5, 5, 15, 35, 7, "#c98f00", 'opacity=".55"') + rect(39.5, 7, 11, 31, 5.5, "#3b2f2a") + rect(41.5, 7, 1.2, 31, 0, "#fff", 'opacity=".15"')
    spindle = circle(45, 50, 9.4, "#c98f00", 'opacity=".6"') + circle(45, 50, 7.8, "#eef0f4") + circle(45, 50, 3, "#262832") + rect(48.8, 48.8, 2.6, 2.4, .4, "#262832")
    marks = '<path d="M8 7v12h7V7M75 7v12h7V7" fill="none" stroke="#b27d00" stroke-width="1.3"/>'
    grip = ridges(14, 92.5, 62, 2, 2.6, "#8a5f00")
    sides = '<path d="M0 62h5v30H0M90 62h-5v30h5" fill="#b27d00" opacity=".4"/>'
    return drawing(w, h, box(w, h, 3), ["#ffcf3a", "#f6b81a", "#e09c05"], "#ffe48d", (11, 67, 68, 21), 1, top + spindle + marks + grip + sides)


def pico():
    w, h = 113, 135
    top = ridges(38, 4, 37, 3, 2.3, "#8c8368") + '<path d="M7 0V135" stroke="#8c8368" stroke-width="1.2" opacity=".55"/><path d="M8.2 0V135" stroke="#fff" stroke-width=".8" opacity=".6"/>'
    return drawing(w, h, box(w, h, 9), ["#fffaf0", "#efe8d6", "#d5ccb5"], "#ffffff", (11.5, 15.5, 92, 111), 5, top)


def msx():
    w, h = 145, 88
    step = rect(0, 56, 145, 1.2, 0, "#000", 'opacity=".6"') + rect(0, 57.2, 145, 1, 0, "#fff", 'opacity=".16"')
    screw = circle(11, 70, 4, "#0b0c11") + circle(11, 70, 2.4, "#4d5160")
    arrow = '<path d="M66 70h13l-6.5 6z" fill="#5d6272"/>'
    return drawing(w, h, box(w, h, 3.5), ["#474955", "#2c2d37", "#1b1c24"], "#7d8393", (19, 7, 107, 44), 1.6, step + screw + arrow)


def vic20():
    w, h = 145, 84
    ribs = ridges(6, 4, 133, 4, 3) + ridges(0, 21, 7, 17, 3.5) + ridges(138, 21, 7, 17, 3.5)
    return drawing(w, h, box(w, h, 2.5), ["#64493d", "#46322a", "#2f211c"], "#9b7c6c", (13, 20, 119, 54), 1.2, ribs)


def gx4000():
    w, h = 138, 133
    arrows = '<path d="M22 117h20l-10 6zM96 117h20l-10 6z" fill="#a9a391"/>'
    line = '<path d="M8 0V112Q8 126 20 126H118Q130 126 130 112V0" fill="none" stroke="#9a947f" stroke-width="1" opacity=".55"/>'
    return drawing(w, h, box(w, h, 4), ["#eeebe0", "#dcd8ca", "#c1bcab"], "#fffdf4", (22, 4.5, 94, 74), 1.2, arrows + line)


def vc4000():
    w, h = 145, 112
    grip = rect(0, 74, 145, 1.2, 0, "#000", 'opacity=".65"') + rect(0, 75.2, 145, 1, 0, "#fff", 'opacity=".16"') + ridges(10, 97, 125, 4, 3)
    return drawing(w, h, box(w, h, 4), ["#40424d", "#2a2b34", "#191a21"], "#787e8e", (6, 6, 133, 64), 1.6, grip)


def super_cassette_vision():
    w, h = 142, 135
    sides = ridges(0, 5, 11, 15, 3.8, "#0d3f5c") + ridges(131, 5, 11, 15, 3.8, "#0d3f5c")
    step = '<path d="M0 64H11L17 72H125L131 64H142" fill="none" stroke="#0d3f5c" stroke-width="1.4" opacity=".7"/><path d="M0 65.5H10.5L16.5 73.5H125.5L131.5 65.5H142" fill="none" stroke="#fff" stroke-width=".8" opacity=".3"/>'
    return drawing(w, h, box(w, h, 4), ["#4cb4dc", "#2f97c4", "#1f759f"], "#9fdcf3", (14, 5, 114, 60), 3, sides + step)


def switch_2():
    """The Switch's card in the red of the Switch 2's, which has no arrow."""
    w, h = 78, 116
    slot = rect(30, 5.6, 18, 2.6, 1, "#fff", 'opacity=".3"') + rect(30, 4.8, 18, 2.6, 1, "#6d0f0c")
    rim = f'<path d="{box(w, h, 7, 4)}" fill="none" stroke="#8f1510" stroke-width="1" opacity=".45"/>'
    return drawing(w, h, box(w, h, 7), ["#f4503a", "#e13325", "#bd1f17"], "#ff9a86", (8.45, 13.45, 61.1, 81.1), 1.3, slot + rim)


DRAWINGS = {f.__name__: f for f in (tape, floppy525, famicom_disk, pico, msx, vic20, gx4000, vc4000, super_cassette_vision, switch_2)}


def main():
    out = pathlib.Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    for name, draw in DRAWINGS.items():
        w, h, (x, y, lw, lh), corner, body, above = draw()
        for suffix, content in (("", body), ("_over", above)):
            if content:
                (out / f"cart_{name}{suffix}.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" stroke-linecap="round" stroke-linejoin="round">{content}</svg>\n')
        print(f"{name}: {w / h:.4f}f, Rect({x / w:.4f}f, {y / h:.4f}f, {(x + lw) / w:.4f}f, {(y + lh) / h:.4f}f), {corner / w:.4f}f")


if __name__ == "__main__":
    main()
