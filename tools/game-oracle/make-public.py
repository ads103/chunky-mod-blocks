#!/usr/bin/env python3
"""Copies classes of a jar and makes their constructors public.

NeoForge does this when the game starts (access transformers), its own classes don't work without it.

usage: make-public.py <jar> <output directory> <class>...
"""
import os
import struct
import sys
import zipfile

# Size of the entries of a constant pool, by their tag. Text (1) has its own length.
SIZES = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}


def make_public(data):
    data = bytearray(data)
    u2 = lambda at: struct.unpack_from('>H', data, at)[0]
    u4 = lambda at: struct.unpack_from('>I', data, at)[0]
    texts = {}
    at, index, count = 10, 1, u2(8)
    while index < count:
        tag = data[at]
        if tag == 1:
            texts[index] = bytes(data[at + 3:at + 3 + u2(at + 1)])
            at += 3 + u2(at + 1)
        else:
            at += 1 + SIZES[tag]
        index += 2 if tag in (5, 6) else 1
    at += 6  # access flags, this class, super class
    at += 2 + 2 * u2(at)  # interfaces
    for members in range(2):  # fields, methods
        entries = u2(at)
        at += 2
        for _ in range(entries):
            if members == 1 and texts[u2(at + 2)] == b'<init>':
                struct.pack_into('>H', data, at, u2(at) & ~0x0006 | 0x0001)
            attributes = u2(at + 6)
            at += 8
            for _ in range(attributes):
                at += 6 + u4(at + 2)
    return bytes(data)


jar, out, classes = sys.argv[1], sys.argv[2], sys.argv[3:]
with zipfile.ZipFile(jar) as source:
    for name in classes:
        target = os.path.join(out, name + '.class')
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, 'wb') as f:
            f.write(make_public(source.read(name + '.class')))
