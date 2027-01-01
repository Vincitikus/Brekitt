#!/usr/bin/env python3
"""Draws the cartridges, tapes and disks that Retro Media, Orbit has no drawing of, or none that looks like the real thing.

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


def drawing(w, h, shell, colors, edge, label, corner, details="", above="", u=1):
    """A shell with light from above, the details on it, and the label. [above] lies over the label's art. Lines are [u] times as wide."""
    x, y, lw, lh = label
    f = 0.9 * u
    frame = rect(x - f, y - f, lw + 2 * f, lh + 2 * f, corner + f, "#181622", 'opacity="0.75"')
    body = (
        f'<defs>{shade("body", colors)}<clipPath id="shell"><path d="{shell}"/></clipPath></defs>'
        f'<path d="{shell}" fill="url(#body)" fill-rule="evenodd"/>'
        f'<g clip-path="url(#shell)"><path d="{shell}" fill="none" stroke="#fff" stroke-width="{6 * u}" opacity="0.14"/>{details}</g>'
        f'<path d="{shell}" fill="none" stroke="{edge}" stroke-width="{1.6 * u}"/>'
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

# The drawings from here on are measured in the pixels of pictures of the real cartridges, about 300 to 400 wide.

DARK = ["#41434e", "#2b2c35", "#1b1c23"]
DARK_EDGE = "#767c8c"
GRAY = ["#bcbec7", "#a3a5b0", "#888a97"]
GRAY_EDGE = "#d6d8e0"


def real(w, h, shell, colors, edge, box_, corner, details="", above=""):
    """Like [drawing], with the label given by its left, top, right and bottom."""
    left, top, right, bottom = box_
    return drawing(w, h, shell, colors, edge, (left, top, right - left, bottom - top), corner, details, above, u=2.8)


def line(path, width=3, dark=0.45):
    """A groove: dark, with light on its lower right side."""
    return (
        f'<path d="{path}" fill="none" stroke="#fff" stroke-width="{width}" opacity="0.22" transform="translate({width * 0.6} {width * 0.6})"/>'
        f'<path d="{path}" fill="none" stroke="#000" stroke-width="{width}" opacity="{dark}"/>'
    )


def grooves(x1, x2, ys, width=3, dark=0.45):
    return line("".join(f"M{x1} {y}H{x2}" for y in ys), width, dark)


def dip(x, y, w, h, r, dark=0.16):
    """A part that lies deeper than the rest."""
    return rect(x, y, w, h, r, "#000", f'opacity="{dark}"') + f'<path d="M{x + r} {y}H{x + w - r}" stroke="#000" stroke-width="3" opacity="0.4"/><path d="M{x + r} {y + h}H{x + w - r}" stroke="#fff" stroke-width="3" opacity="0.3"/>'


def arrow(x, y, w, h):
    return f'<path d="M{x - w / 2} {y}H{x + w / 2}L{x} {y + h}Z" fill="#000" fill-opacity="0.28" stroke="#fff" stroke-opacity="0.25" stroke-width="2"/>'


def screw(x, y, r=8):
    return circle(x, y, r, "#2b2c33") + circle(x, y, r * 0.72, "#c9a86a") + f'<path d="M{x - r * .5} {y}h{r}M{x} {y - r * .5}v{r}" stroke="#2b2c33" stroke-width="2"/>'


def contacts(x, y, w, h, n, board="#4c7a56"):
    step = w / n
    return rect(x, y, w, h, 2, board) + "".join(rect(round(x + step * (i + 0.16), 2), y + h * 0.12, round(step * 0.68, 2), h * 0.88, 1, "#dcb65a") for i in range(n))


def nes():
    shell = "M8 2H292Q298 2 298 8V274H284V334Q284 338 280 338H20Q16 338 16 334V274H2V8Q2 2 8 2Z"
    ribs = rect(56, 2, 56, 272, 0, "#000", 'opacity="0.10"') + line("M56 2V274M112 2V274") + grooves(60, 108, range(20, 270, 15), 3.5)
    return real(300, 340, shell, GRAY, GRAY_EDGE, (118, 6, 262, 234), 4, ribs + line("M2 274H298") + arrow(190, 252, 26, 15))


def famicom():
    shell = "M12 2H403Q413 2 413 12V222Q413 232 403 232H391V260Q391 268 383 268H36Q28 268 28 260V232H12Q2 232 2 222V12Q2 2 12 2Z"
    return real(415, 270, shell, ["#fbf5e6", "#ece3cf", "#d5cab2"], "#ffffff", (28, 25, 388, 201), 6, dip(18, 15, 380, 196, 10, 0.10) + line("M28 232H391"))


def snes():
    shell = "M8 10H62V2H358V10H412Q418 10 418 16V252Q418 258 412 258H358V266H62V258H8Q2 258 2 252V16Q2 10 8 10Z"
    sides = line("M62 2V266M358 2V266") + "".join(grooves(a, b, range(42, 250, 32)) for a, b in ((2, 62), (358, 418)))
    return real(420, 268, shell, GRAY, GRAY_EDGE, (111, 2, 338, 119), 8, sides + dip(74, 160, 272, 24, 12, 0.3) + screw(34, 241, 9) + screw(386, 241, 9))


def super_famicom():
    lines = line("M61 148V302M354 148V302") + "".join(grooves(a, b, range(26, 90, 14)) for a, b in ((2, 13), (405, 416)))
    slot = dip(87, 186, 242, 22, 11, 0.16) + line("M162 189V205M246 189V205")
    return real(418, 304, box(418, 304, 14, 2), ["#eeeef0", "#dedfe3", "#c6c8ce"], "#ffffff", (26, 15, 390, 145), 14, lines + slot + screw(20, 281, 9) + screw(398, 281, 9))


def n64():
    shell = "M12 32Q200 -28 388 32Q397 35 397 44L398 256Q398 264 390 264H10Q2 264 2 256L3 44Q3 35 12 32Z"
    sides = line("M78 15V264M320 15V264") + line("M3 184L24 194Q28 197 28 202V264M397 184L376 194Q372 197 372 202V264")
    return real(400, 266, shell, GRAY, GRAY_EDGE, (101, 22, 296, 243), 18, sides)


def virtual_boy():
    w, h = 322, 313
    foot = rect(0, 268, w, 45, 0, "#17181e") + rect(0, 266, w, 4, 0, "#000", 'opacity="0.5"')
    return real(w, h, box(w, h, 30, 2), ["#dcdde3", "#bfc1ca", "#a2a4b0"], "#eef0f4", (50, 30, 273, 211), 5, foot + line("M36 8V266M286 8V266") + arrow(161, 238, 22, 15))


def boy(shell, label, corner, low):
    """What the cartridges of the Game Boy and of the Game Boy Color share: the lines beside the round field, and the steps at the sides."""
    return "".join(grooves(a, b, range(38, 86, 13)) for a, b in ((0, 46), (276, 322))) + dip(33, 25, 252, 64, 32, 0.14) + line(f"M12 {low}V148H0M310 {low}V148H322") + arrow(162, 318, 40, 24)


def game_boy():
    shell = "M10 2H286Q292 2 292 8V19H314Q320 19 320 25V346H2V10Q2 2 10 2Z"
    return real(322, 348, shell, GRAY, GRAY_EDGE, (42, 107, 282, 305), 8, boy(shell, None, 8, 348))


def game_boy_color():
    """The see-through one that only the Game Boy Color takes. It bulges at the top and has no cut corner."""
    w, h = 304, 350
    shell = "M26 6Q152 -2 278 6Q292 8 294 22L302 76V330Q302 348 284 348H20Q2 348 2 330V76L10 22Q12 8 26 6Z"
    top = '<path d="M26 6Q152 -2 278 6Q286 7 288 16L270 84Q152 96 34 84L16 16Q18 7 26 6Z" fill="#fff" opacity="0.28"/>' + "".join(grooves(a, b, range(30, 78, 14)) for a, b in ((4, 26), (278, 300)))
    board = rect(20, 92, 264, 222, 6, "#2f6a4e", 'opacity="0.55"')
    return real(w, h, shell, ["#858d94", "#636b72", "#4c5359"], "#c3cbd1", (50, 114, 256, 318), 8, top + board)


def game_boy_advance():
    shell = "M14 2H404Q416 2 416 14V36Q416 46 407 46V228Q407 238 397 238H21Q11 238 11 228V46Q2 46 2 36V14Q2 2 14 2Z"
    arch = line("M11 46H36Q62 46 92 28Q209 4 326 28Q356 46 382 46H407")
    return real(418, 240, shell, DARK, DARK_EDGE, (54, 54, 366, 212), 10, arch + dip(44, 45, 332, 176, 12, 0.2) + line("M170 224L209 234L248 224"))


def ds():
    shell = "M14 2H306Q318 2 318 14V294L314 300V332Q314 346 300 346H34Q6 346 6 318V300L2 294V14Q2 2 14 2Z"
    return real(320, 348, shell, DARK, DARK_EDGE, (28, 17, 291, 306), 8, dip(20, 10, 279, 304, 12, 0.22) + line("M6 300Q6 318 20 318H314"))


def three_ds():
    shell = "M14 2H334Q346 2 346 14V50Q346 62 336 62Q327 62 327 72V332Q327 346 313 346H34Q6 346 6 318V300L2 294V14Q2 2 14 2Z"
    return real(348, 348, shell, ["#fbfcfd", "#eceef1", "#d3d6dc"], "#ffffff", (32, 31, 297, 318), 8, dip(24, 23, 281, 303, 12, 0.07) + line("M6 300Q6 334 34 334H327", dark=0.25))


def master_system():
    w, h = 400, 255
    return real(w, h, box(w, h, 5, 2), ["#33353e", "#23242b", "#17181d"], DARK_EDGE, (8, 5, 392, 57), 3, grooves(0, w, (64, 72, 80), 4, 0.7))


def genesis():
    shell = "M24 5Q210 -3 396 5Q408 6 410 18L418 66V212L409 256Q406 268 394 268H26Q14 268 11 256L2 212V66L10 18Q12 6 24 5Z"
    return real(420, 270, shell, ["#3c3e48", "#26272f", "#17181d"], DARK_EDGE, (61, 4, 360, 241), 8, line("M50 2V238Q50 252 64 252H356Q370 252 370 238V2"))


def sega_32x():
    shell = "M18 2H400Q410 2 410 14L416 108Q416 150 402 184L384 250Q378 266 362 266H56Q40 266 34 250L16 184Q2 150 2 108L8 14Q8 2 18 2Z"
    ribs = "".join(rect(x, 244, 8, 22, 4, "#000", 'opacity="0.4"') + rect(x + 8, 246, 2, 20, 0, "#fff", 'opacity="0.18"') for x in (105, 145, 185, 225, 265, 305))
    frame = line("M64 14H354L346 182Q342 208 318 210H100Q76 208 72 182Z") + line("M8 20Q30 30 34 90L64 200Q72 222 96 224H322Q346 222 354 200L384 90Q388 30 410 20", dark=0.3)
    return real(418, 268, shell, DARK, DARK_EDGE, (71, 28, 347, 194), 12, frame + ribs)


def game_gear():
    w, h = 342, 346
    handle = '<path d="M0 142Q20 142 20 116V80Q20 38 66 36H276Q322 38 322 80V116Q322 142 342 142V0H0Z" fill="#fff" opacity="0.07"/>' + line("M0 142Q20 142 20 116V80Q20 38 66 36H276Q322 38 322 80V116Q322 142 342 142", 4)
    return real(w, h, box(w, h, 9, 2), DARK, DARK_EDGE, (28, 64, 314, 269), 16, handle + dip(104, 291, 134, 36, 18, 0.25) + grooves(110, 232, (8, 14), 2))


def atari_2600():
    w, h = 285, 346
    sides = "".join(grooves(a, b, range(216, 340, 9), 3.5) for a, b in ((0, 14), (271, 285)))
    return real(w, h, box(w, h, 7, 2), DARK, DARK_EDGE, (24, 20, 262, 306), 5, line("M14 12H271V346M14 12V346") + sides)


def atari_5200():
    teeth = range(24, 320, 22)
    shell = "M22 2H354L370 20" + "".join(f"V{y}H374V{y + 11}H368" for y in teeth) + "V340Q368 346 362 346H14Q8 346 8 340" + "".join(f"V{y + 11}H2V{y}H8" for y in reversed(teeth)) + "V20Z"
    frame = dip(36, 20, 304, 250, 10, 0.28) + line("M36 270L60 262M340 270L316 262")
    return real(376, 348, shell, ["#34363f", "#24252c", "#18191e"], DARK_EDGE, (44, 29, 334, 265), 9, frame)


def atari_7800():
    w, h = 285, 348
    return real(w, h, box(w, h, 7, 2), DARK, DARK_EDGE, (15, 24, 267, 331), 10, "")


def atari_xe():
    """The gray cartridge of the XE, with its contacts in view."""
    shell = "M14 2H262Q274 2 274 14V30" + "".join(f"L268 {y + 9}L274 {y + 18}" for y in range(30, 246, 18)) + "V282L266 288V338H10V288L2 282V246" + "".join(f"L8 {y + 9}L2 {y}" for y in range(228, 29, -18)) + "V14Q2 2 14 2Z"
    foot = dip(38, 284, 200, 54, 4, 0.5) + contacts(48, 296, 180, 30, 15, "#3d4a44")
    return real(276, 340, shell, ["#f0efe9", "#dedcd3", "#c2c0b5"], "#ffffff", (18, 24, 258, 260), 8, foot)


def lynx():
    w, h = 334, 338
    dots = "".join(circle(x, 17, 6, "#0c0d11") for x in (20, 39, 58, 77, 96, 115, 219, 238, 257, 276, 295, 314))
    lines = line("M131 10Q157 14 157 40V70M167 10V70M203 10Q177 14 177 40V70", 5)
    return real(w, h, box(w, h, 15, 2), ["#62656f", "#4a4d56", "#34363e"], "#9ba0ad", (7, 80, 327, 292), 6, dots + lines + contacts(8, 296, 318, 34, 34, "#2f3238"))


def neo_geo_aes():
    shell = "M14 12H92Q104 12 112 6Q118 2 126 2H302Q310 2 316 6Q324 12 336 12H406Q418 12 418 24V304Q418 318 404 318H16Q2 318 2 304V24Q2 12 14 12Z"
    return real(420, 320, shell, ["#3a3c46", "#24252c", "#17181d"], DARK_EDGE, (116, 3, 308, 140), 9, grooves(2, 418, range(262, 316, 11), 4, 0.6) + line("M110 8V132Q110 146 124 146H300Q314 146 314 132V8", 3, 0.3))


def colecovision():
    shell = "M12 2H278Q281 2 281 6V10H287V80H281V340Q281 346 275 346H14Q8 346 8 340V80H2V10H8V6Q8 2 12 2Z"
    sides = "".join(grooves(a, b, range(18, 80, 9), 3.5) for a, b in ((0, 14), (275, 289)))
    return real(289, 348, shell, DARK, DARK_EDGE, (28, 12, 261, 250), 10, sides + dip(18, 4, 253, 274, 6, 0.14))


def channel_f():
    w, h = 255, 348
    return real(w, h, box(w, h, 6, 2), ["#ffc93a", "#f5b112", "#dc9500"], "#ffe48d", (25, 39, 230, 276), 11, grooves(0, w, range(284, 346, 11), 4, 0.32) + line("M0 16H255", 2, 0.2))


def arcadia_2001():
    w, h = 218, 348
    return real(w, h, box(w, h, 7, 2), DARK, DARK_EDGE, (12, 12, 206, 337), 3)


def creativision():
    w, h = 281, 346
    sides = "".join(grooves(a, b, range(262, 340, 13), 5, 0.6) for a, b in ((0, 18), (263, 281)))
    return real(w, h, box(w, h, 6, 2), DARK, DARK_EDGE, (28, 252, 253, 339), 4, rect(26, 174, 229, 10, 2, "#000", 'opacity="0.35"') + grooves(26, 255, (174,)) + line("M0 246H281", 2, 0.3) + sides)


def commodore_64():
    w, h = 272, 340
    return real(w, h, box(w, h, 6, 2), DARK, DARK_EDGE, (18, 12, 254, 186), 5, dip(8, 4, 256, 190, 5, 0.18) + grooves(0, w, (306,), 3))


def mega_duck():
    shell = "M14 2H283Q295 2 295 14V290Q295 301 284 301V343H13V301Q2 301 2 290V14Q2 2 14 2Z"
    low = contacts(13, 303, 271, 42, 17, "#3d4a44") + line("M2 301H295")
    return real(297, 345, shell, ["#656972", "#4c5059", "#383b43"], "#9ba0ad", (27, 53, 269, 287), 9, low + grooves(32, 265, (18, 34), 5) + circle(12, 132, 6, "#000", 'opacity="0.45"') + circle(285, 132, 6, "#000", 'opacity="0.45"'))


def game_com():
    shell = "M14 9Q180 -5 346 9Q358 10 358 22V222Q352 236 352 250Q358 260 358 272V332Q358 345 345 345H15Q2 345 2 332V272Q2 260 8 250Q8 236 2 222V22Q2 10 14 9Z"
    return real(360, 347, shell, DARK, DARK_EDGE, (25, 52, 336, 215), 9, line("M14 24Q180 10 346 24", 3, 0.3) + arrow(181, 287, 60, 33))


def swan(colors, edge, board):
    shell = "M10 2H406Q414 2 414 10V190H410V214L414 220V244Q414 250 408 250H398V196H18V250H8Q2 250 2 244V220L6 214V190H2V10Q2 2 10 2Z"
    return real(416, 252, shell, colors, edge, (12, 36, 404, 186), 8, dip(140, 6, 140, 18, 6, 0.2) + line("M2 196H414"), ), board


def swan_drawing(colors, edge, board):
    (w, h, label, corner, body, above), board = swan(colors, edge, board)
    return w, h, label, corner, contacts(18, 190, 380, 58, 48, board) + body, above


def wonderswan():
    return swan_drawing(["#4b4d57", "#33353d", "#25262d"], "#8d93a2", "#7c8f6c")


def wonderswan_color():
    return swan_drawing(["#d4e4ea", "#a9c3cd", "#86a5b1"], "#eefaff", "#4c8a5c")


def ps_vita():
    shell = "M14 20Q124 -16 234 20Q245 24 245 34V331Q245 345 231 345H44L2 309V34Q2 24 14 20Z"
    return real(247, 347, shell, DARK, DARK_EDGE, (17, 46, 222, 304), 8, dip(10, 38, 219, 273, 10, 0.2) + line("M95 312L124 326L153 312", 3, 0.3))


REAL = (
    nes, famicom, snes, super_famicom, n64, virtual_boy, game_boy, game_boy_color, game_boy_advance, ds, three_ds, master_system, genesis, sega_32x, game_gear,
    atari_2600, atari_5200, atari_7800, atari_xe, lynx, neo_geo_aes, colecovision, channel_f, arcadia_2001, creativision, commodore_64, mega_duck, game_com,
    wonderswan, wonderswan_color, ps_vita,
)
DRAWINGS = {f.__name__: f for f in (tape, floppy525, famicom_disk, pico, msx, vic20, gx4000, vc4000, super_cassette_vision, switch_2) + REAL}

# The pictures whose name can't be a function's, or that had another before.
NAMES = {"three_ds": "3ds", "sega_32x": "32x", "atari_xe": "xegs", "commodore_64": "c64gs"}


def main():
    out = pathlib.Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    for name, draw in DRAWINGS.items():
        w, h, (x, y, lw, lh), corner, body, above = draw()
        for suffix, content in (("", body), ("_over", above)):
            if content:
                (out / f"cart_{NAMES.get(name, name)}{suffix}.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" stroke-linecap="round" stroke-linejoin="round">{content}</svg>\n')
        print(f"{name}: {w / h:.4f}f, Rect({x / w:.4f}f, {y / h:.4f}f, {(x + lw) / w:.4f}f, {(y + lh) / h:.4f}f), {corner / w:.4f}f")


if __name__ == "__main__":
    main()
