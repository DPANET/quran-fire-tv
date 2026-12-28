#!/usr/bin/env python3
"""Asks the audio servers for random ayahs of the reciters the TV version added, without downloading them.

Needs curl. Takes a few seconds. Fails if an ayah is missing.
"""
import json
import random
import subprocess
import sys
from pathlib import Path

AYAHS = [int(n) for n in """
7 286 200 176 120 165 206 75 129 109 123 111 43 52 99 128 111 110 98 135 112 78 118 64 77 227 93 88 69 60
34 30 73 54 45 83 182 88 75 85 54 53 89 59 37 35 38 29 18 45 60 49 62 55 78 96 29 22 24 13 14 11 11 18 12
12 30 52 52 44 28 28 20 56 40 31 50 40 46 42 29 19 36 25 22 17 19 26 30 20 15 21 11 8 8 19 5 8 8 11 11 8 3
9 5 4 7 3 6 3 5 4 5 6""".split()]
CATALOG = Path(__file__).parent.parent / "common/audio/catalogs/hafs.json"
SAMPLE = 100


def problems(url):
    ayahs = [(sura, ayah) for sura, count in enumerate(AYAHS, 1) for ayah in range(1, count + 1)]
    # the first one is also played as the basmallah
    expected = {f"{url}{sura:03}{ayah:03}.mp3" for sura, ayah in [(1, 1), *random.sample(ayahs, SAMPLE)]}
    config = "".join(f'url = "{file}"\noutput = "/dev/null"\n' for file in expected)
    answer = subprocess.run(
        ["curl", "-sS", "--head", "--parallel", "--parallel-max", "16", "--retry", "3", "--max-time", "60",
         "--config", "-", "--write-out", "%{http_code} %header{content-length} %{url}\n"],
        input=config, capture_output=True, text=True).stdout
    found = set()
    for line in answer.splitlines():
        parts = line.split()
        if len(parts) == 3 and parts[0] == "200" and int(parts[1]) > 1000:
            found.add(parts[2])
    return sorted(expected - found)


def main():
    assert len(AYAHS) == 114 and sum(AYAHS) == 6236
    failed = False
    for reciter in json.loads(CATALOG.read_text())["qaris"]:
        if reciter["id"] <= 1000:
            continue
        wrong = problems(reciter["url"])
        print(reciter["path"], "OK" if not wrong else f"{len(wrong)} missing", flush=True)
        print("".join(f"  {line}\n" for line in wrong[:10]), end="", flush=True)
        failed = failed or bool(wrong)
    sys.exit(failed)


if __name__ == "__main__":
    main()
