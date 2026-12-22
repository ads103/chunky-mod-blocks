#!/usr/bin/env python3
"""Writes the synthetic model pack that the golden test bakes (src/test/resources/golden/pack).

The pack has models that exercise the things that decide where a texture lands on a face: default
and explicit uv rectangles, face rotation, element rotation (angle, axis, origin, rescale), model
rotation (x, y), uvlock, flat elements, parents and texture variables. Every model gets a block
state with all 32 combinations of x, y and uvlock, so the game-oracle tools bake all of them.

usage: make-golden-pack.py <output directory>
"""
import json
import os
import struct
import sys
import zlib


def png(path, pixel):
    raw = b''
    for y in range(16):
        raw += b'\x00' + b''.join(bytes(pixel(x, y)) for x in range(16))

    def chunk(kind, data):
        body = kind + data
        return struct.pack('>I', len(data)) + body + struct.pack('>I', zlib.crc32(body) & 0xffffffff)

    data = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 16, 16, 8, 6, 0, 0, 0)) \
        + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')
    with open(path, 'wb') as f:
        f.write(data)


def faces(texture, **overrides):
    result = {}
    for d in ('down', 'up', 'north', 'south', 'west', 'east'):
        face = {'texture': texture}
        face.update(overrides.get(d, {}))
        result[d] = face
    return result


def elements_cube(texture='#all', **overrides):
    return [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces(texture, **overrides)}]


MODELS = {
    'cube': {'textures': {'all': 'golden:block/a'}, 'elements': elements_cube()},
    'columns': {
        'textures': {'a': 'golden:block/a', 'b': 'golden:block/b'},
        'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {
            'down': {'texture': '#b'}, 'up': {'texture': '#a'}, 'north': {'texture': '#b'},
            'south': {'texture': '#a'}, 'west': {'texture': '#b'}, 'east': {'texture': '#a'}}}]},
    'box': {'textures': {'all': 'golden:block/a'},
            'elements': [{'from': [2, 3, 4], 'to': [13, 12, 14], 'faces': faces('#all')}]},
    'uvs': {'textures': {'all': 'golden:block/a'}, 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {
        'down': {'texture': '#all', 'uv': [0, 0, 8, 16]},
        'up': {'texture': '#all', 'uv': [4, 2, 12, 10]},
        'north': {'texture': '#all', 'uv': [16, 0, 0, 16]},
        'south': {'texture': '#all', 'uv': [0, 16, 16, 0]},
        'west': {'texture': '#all', 'uv': [8, 8, 16, 16]},
        'east': {'texture': '#all', 'uv': [2, 12, 14, 4]}}}]},
    'face_rotation': {'textures': {'all': 'golden:block/a'}, 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {
        'down': {'texture': '#all', 'uv': [0, 0, 8, 16], 'rotation': 90},
        'up': {'texture': '#all', 'uv': [4, 2, 12, 10], 'rotation': 180},
        'north': {'texture': '#all', 'uv': [0, 0, 16, 8], 'rotation': 270},
        'south': {'texture': '#all', 'rotation': 90},
        'west': {'texture': '#all', 'uv': [8, 0, 16, 16], 'rotation': 180},
        'east': {'texture': '#all', 'uv': [0, 4, 16, 12], 'rotation': 270}}}]},
    'stairs_like': {'textures': {'all': 'golden:block/a', 'side': 'golden:block/b'}, 'elements': [
        {'from': [0, 0, 0], 'to': [16, 8, 16], 'faces': {
            'down': {'texture': '#all', 'cullface': 'down'}, 'up': {'texture': '#all'},
            'north': {'texture': '#side', 'cullface': 'north'}, 'south': {'texture': '#side'},
            'west': {'texture': '#side', 'cullface': 'west'}, 'east': {'texture': '#side', 'cullface': 'east'}}},
        {'from': [8, 8, 0], 'to': [16, 16, 16], 'faces': {
            'up': {'texture': '#all', 'uv': [8, 0, 16, 16]}, 'north': {'texture': '#side', 'uv': [0, 0, 8, 8]},
            'south': {'texture': '#side', 'uv': [8, 0, 16, 8]}, 'west': {'texture': '#side', 'uv': [0, 0, 16, 8]},
            'east': {'texture': '#side', 'uv': [0, 0, 16, 8], 'cullface': 'east'}}}]},
    'flat': {'textures': {'all': 'golden:block/a'}, 'elements': [
        {'from': [0, 0, 8], 'to': [16, 16, 8], 'faces': {'north': {'texture': '#all'}, 'south': {'texture': '#all'}}},
        {'from': [8, 0, 0], 'to': [8, 16, 16], 'faces': {'west': {'texture': '#all', 'uv': [0, 0, 16, 8]},
                                                          'east': {'texture': '#all', 'rotation': 90}}}]},
    'rotated_elements': {'textures': {'all': 'golden:block/a', 'b': 'golden:block/b'}, 'elements': [
        {'from': [6, 0, 6], 'to': [10, 12, 10], 'rotation': {'origin': [8, 0, 8], 'axis': 'x', 'angle': 22.5},
         'faces': faces('#all')},
        {'from': [0, 0, 6], 'to': [16, 3, 10], 'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': 45, 'rescale': True},
         'faces': faces('#b')},
        {'from': [3, 5, 3], 'to': [7, 9, 13], 'rotation': {'origin': [5, 7, 8], 'axis': 'z', 'angle': -22.5},
         'faces': faces('#all', up={'uv': [2, 2, 10, 14]}, north={'rotation': 90})},
        {'from': [9, 9, 2], 'to': [14, 14, 7], 'rotation': {'origin': [11.5, 11.5, 4.5], 'axis': 'y', 'angle': -45},
         'faces': faces('#b')},
        {'from': [1, 1, 10], 'to': [9, 5, 15], 'rotation': {'origin': [8, 3, 12], 'axis': 'x', 'angle': -45, 'rescale': True},
         'faces': faces('#all')}]},
    'variables': {'textures': {'first': '#second', 'second': '#third', 'third': 'golden:block/b', 'all': 'golden:block/a'},
                  'elements': [{'from': [0, 0, 0], 'to': [16, 8, 16], 'faces': {
                      'up': {'texture': '#first'}, 'down': {'texture': 'all'}, 'north': {'texture': 'third'},
                      'south': {'texture': '#all'}, 'west': {'texture': '#second'}, 'east': {'texture': 'first'}}}]},
    'child_of_cube': {'parent': 'golden:block/cube', 'textures': {'all': 'golden:block/b'}},
    'child_of_stairs': {'parent': 'golden:block/stairs_like', 'textures': {'all': 'golden:block/b', 'side': 'golden:block/a'}},
}


def main(out):
    models = os.path.join(out, 'assets', 'golden', 'models', 'block')
    states = os.path.join(out, 'assets', 'golden', 'blockstates')
    textures = os.path.join(out, 'assets', 'golden', 'textures', 'block')
    for d in (models, states, textures):
        os.makedirs(d, exist_ok=True)
    png(os.path.join(textures, 'a.png'), lambda x, y: (x * 16, y * 16, 128, 255))
    png(os.path.join(textures, 'b.png'), lambda x, y: (255 - x * 16, y * 8, 40 + x * 8, 0 if (x, y) == (3, 3) else 255))
    for name, model in MODELS.items():
        with open(os.path.join(models, name + '.json'), 'w') as f:
            json.dump(model, f, indent=1, sort_keys=True)
        variants = {}
        for x in (0, 90, 180, 270):
            for y in (0, 90, 180, 270):
                for uvlock in (False, True):
                    variant = {'model': 'golden:block/' + name}
                    if x:
                        variant['x'] = x
                    if y:
                        variant['y'] = y
                    if uvlock:
                        variant['uvlock'] = True
                    variants['x=%d,y=%d,uvlock=%s' % (x, y, str(uvlock).lower())] = variant
        with open(os.path.join(states, name + '.json'), 'w') as f:
            json.dump({'variants': variants}, f, indent=1, sort_keys=True)


if __name__ == '__main__':
    main(sys.argv[1])
