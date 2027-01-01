#!/usr/bin/env python3
"""The flags of foreign numbers, as bundled images.

One PNG per country of NumberCountry.kt's tables, and a globe for a country without a flag - drawn
from Google's Noto Color Emoji (SIL Open Font License), never left to the phone's own emoji font,
which may lack flags or draw them differently. The same images as in shiroikuma-rindenwa.

    python3 tools/flags.py      # writes app/src/main/res/drawable-nodpi/flag_*.png and CountryFlags.kt
"""
import os
import re
import sys

from PIL import Image, ImageDraw, ImageFont

FONT = "/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf"
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "drawable-nodpi")
SIZE = (136, 128)
KOTLIN = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "kotlin", "org", "fossify", "phone", "helpers")


def countries() -> list:
    with open(os.path.join(KOTLIN, "NumberCountry.kt"), encoding="utf-8") as source:
        text = source.read()
    found = set(re.findall(r"\b\d{1,3}:([A-Z]{2})\b", text))
    found.update(re.findall(r"\b([A-Z]{2}):\d{3}", text))
    return sorted(found | {"KZ"})


def write_table(names: list) -> None:
    lines = "".join(f'        "{name}" to R.drawable.flag_{name.lower()},\n' for name in names)
    with open(os.path.join(KOTLIN, "CountryFlags.kt"), "w", encoding="utf-8") as out:
        out.write(
            "package org.fossify.phone.helpers\n\nimport org.fossify.phone.R\n\n"
            "/** The bundled flags by country code. Written by `tools/flags.py`; do not edit by hand. */\n"
            "object CountryFlags {\n    private val FLAGS: Map<String, Int> = mapOf(\n" + lines +
            "    )\n\n    /** The flag of [region], or the globe for a country without one. */\n"
            "    fun of(region: String): Int = FLAGS[region] ?: R.drawable.flag_globe\n}\n"
        )


def render(text: str, name: str, font) -> None:
    image = Image.new("RGBA", SIZE, (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    box = draw.textbbox((0, 0), text, font=font, embedded_color=True)
    x = (SIZE[0] - (box[2] - box[0])) // 2 - box[0]
    y = (SIZE[1] - (box[3] - box[1])) // 2 - box[1]
    draw.text((x, y), text, font=font, embedded_color=True)
    image.save(os.path.join(OUT, f"flag_{name}.png"), optimize=True)


def main() -> int:
    font = ImageFont.truetype(FONT, 109)
    os.makedirs(OUT, exist_ok=True)
    names = countries()
    for country in names:
        flag = "".join(chr(0x1F1E6 + ord(letter) - ord("A")) for letter in country)
        render(flag, country.lower(), font)
    render("\U0001F310", "globe", font)
    write_table(names)
    return 0


if __name__ == "__main__":
    sys.exit(main())
