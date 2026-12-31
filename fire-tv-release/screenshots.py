#!/usr/bin/env python3
"""Takes screenshots for the store from the connected Fire TV, virtual or real.

  python3 screenshots.py

Bring up a screen of the app with the remote, then press Enter here. Amazon wants 3 to 10 pictures
of 1920 x 1080 without transparency, which is how this saves them, in listing/screenshots/.
"""
import pathlib
import struct
import subprocess
import sys
import zlib

SIZE = (1920, 1080)
FOLDER = pathlib.Path(__file__).parent / 'listing' / 'screenshots'
SCREENS = [
    '1. Two pages, with nothing over them',
    '2. The bars at the top and bottom, while a recitation plays',
    '3. An ayah chosen, with its menu open',
    "4. An ayah's tafsir beside its page",
    '5. The list of surahs',
    '6. The list of reciters',
    '7. Dark pages',
    '8. Memorize, with its buttons',
]


def rgb_png(raw):
    """Turns what screencap sends (a header, then 4 bytes for each point) into a PNG."""
    width, height = struct.unpack_from('<II', raw)
    header = len(raw) - width * height * 4
    if header not in (12, 16):
        sys.exit("The Fire TV sent a picture that this script can't read.")
    if (width, height) != SIZE:
        sys.exit(f'The Fire TV shows {width} x {height}. Choose a 1080p device.')
    points = memoryview(raw)[header:]
    colours = bytearray(width * height * 3)
    for channel in range(3):
        colours[channel::3] = points[channel::4]
    row = width * 3
    lines = b''.join(b'\0' + colours[start:start + row] for start in range(0, len(colours), row))

    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))

    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 2, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress(lines, 9)) + chunk(b'IEND', b''))


def main():
    FOLDER.mkdir(parents=True, exist_ok=True)
    for number, screen in enumerate(SCREENS, 1):
        if input(f'{screen}\n   Enter to take it, s to skip: ').strip().lower() == 's':
            continue
        try:
            raw = subprocess.run(['adb', 'exec-out', 'screencap'], check=True, capture_output=True).stdout
        except FileNotFoundError:
            sys.exit('Install adb first. It comes with Android Studio.')
        except subprocess.CalledProcessError as error:
            sys.exit(f"adb couldn't take it: {error.stderr.decode(errors='replace').strip()}")
        file = FOLDER / f'{number}.png'
        file.write_bytes(rgb_png(raw))
        print(f'   Saved {file}')


if __name__ == '__main__':
    main()
