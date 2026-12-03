#!/usr/bin/env python3
"""Plays a synthetic note through the speakers so a simulator or emulator mic can hear it.

    scripts/play-tone.py E4
    scripts/play-tone.py B3 --cents -20 --seconds 8
    scripts/play-tone.py 440
"""

import argparse
import math
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import wave


NAMES = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}
SAMPLE_RATE = 48000
FADE_SECONDS = 0.05
HARMONICS = 4


def frequency(note):
    match = re.fullmatch(r'([A-Ga-g])([#b]?)(-?\d)', note)
    if match is None:
        return float(note)
    name, accidental, octave = match.groups()
    midi = 12 * (int(octave) + 1) + NAMES[name.upper()] + {'#': 1, 'b': -1, '': 0}[accidental]
    return 440.0 * 2 ** ((midi - 69) / 12)


def write_wav(path, hz, seconds, volume):
    count = int(seconds * SAMPLE_RATE)
    frames = bytearray()
    for i in range(count):
        t = i / SAMPLE_RATE
        value = sum(math.sin(2 * math.pi * hz * k * t) / k for k in range(1, HARMONICS + 1))
        envelope = min(1.0, t / FADE_SECONDS, (seconds - t) / FADE_SECONDS)
        frames += struct.pack('<h', int(value * envelope * volume * 0.5 * 32767))
    with wave.open(path, 'wb') as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(SAMPLE_RATE)
        out.writeframes(bytes(frames))


def player():
    for command in (['afplay'], ['paplay'], ['aplay', '-q']):
        if shutil.which(command[0]):
            return command
    sys.exit('no audio player found (afplay, paplay or aplay)')


def main():
    parser = argparse.ArgumentParser(description='Play a test note for the tuner.')
    parser.add_argument('note', help='note name like E4, F#3, Bb2, or a frequency in Hz')
    parser.add_argument('--cents', type=float, default=0.0, help='detune, e.g. -20 for 20 cents flat')
    parser.add_argument('--seconds', type=float, default=5.0)
    parser.add_argument('--volume', type=float, default=0.9, help='0..1')
    args = parser.parse_args()

    try:
        hz = frequency(args.note) * 2 ** (args.cents / 1200)
    except ValueError:
        sys.exit(f'not a note or frequency: {args.note}')
    print(f'{hz:.2f} Hz for {args.seconds:g} s')

    with tempfile.NamedTemporaryFile(suffix='.wav') as file:
        write_wav(file.name, hz, args.seconds, max(0.0, min(1.0, args.volume)))
        subprocess.run(player() + [file.name], check=True)


if __name__ == '__main__':
    main()
