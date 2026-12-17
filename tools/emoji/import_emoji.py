#!/usr/bin/env python3
"""Imports the emoji shortcodes (`:tada:`) that GitHub, GitLab, Forgejo and Gitea turn into emoji.

Fetches GitHub's gemoji list at a pinned commit and writes into core/model's resources:

- emoji/shortcodes.tsv: one line per shortcode, the code then a tab then its emoji, sorted by code;
- emoji/NOTICE.md: where the list comes from, and its license.

Only codes that stand for a Unicode emoji are kept: GitHub's own pictures (`:octocat:`) have no character.

    python3 tools/emoji/import_emoji.py
"""

import json
import os
import urllib.request

COMMIT = "fadaeaf1f1a9be82b321316a6c5502e43138b2f6"
SOURCE = f"https://raw.githubusercontent.com/github/gemoji/{COMMIT}/db/emoji.json"
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, "core", "model", "src", "main", "resources", "emoji")


def main():
    with urllib.request.urlopen(SOURCE) as response:
        entries = json.load(response)
    codes = {}
    for entry in entries:
        character = entry.get("emoji")
        if not character:
            continue
        for alias in entry.get("aliases", []):
            codes.setdefault(alias, character)
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "shortcodes.tsv"), "w", encoding="utf-8", newline="\n") as out:
        for code in sorted(codes):
            out.write(f"{code}\t{codes[code]}\n")
    with open(os.path.join(OUT, "NOTICE.md"), "w", encoding="utf-8", newline="\n") as notice:
        notice.write(
            "# Emoji shortcodes\n\n"
            "Shortcodes and their emoji come from GitHub's gemoji, imported by `tools/emoji/import_emoji.py`.\n\n"
            f"https://github.com/github/gemoji at {COMMIT}, MIT License, Copyright (c) 2019 GitHub, Inc.\n"
        )


if __name__ == "__main__":
    main()
