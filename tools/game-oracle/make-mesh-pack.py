#!/usr/bin/env python3
"""Writes the pack with 3D models that MeshGoldenTest uses (src/test/resources/golden/mesh).

It has OBJ files with all that NeoForge reads in them, models that are moved and turned ("transform"), models of
several parts and hidden parts ("visibility"). The textures are rulers: red and green say where a pixel is, blue
says which texture it is.

usage: make-mesh-pack.py <output directory>
"""
import json
import math
import os
import struct
import sys
import zlib


def ruler(name):
    blue = zlib.crc32(name.encode()) & 255
    raw = b''.join(b'\0' + b''.join(bytes((x * 4, y * 4, blue)) for x in range(64)) for y in range(64))

    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))

    return b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 64, 64, 8, 2, 0, 0, 0)) \
        + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')


class Obj:
    """Collects faces. A face is a material and corners (x, y, z, u, v)."""

    def __init__(self, library='shapes.mtl'):
        self.lines = ['# made by make-mesh-pack.py', 'mtllib ' + library]
        self.v = self.vt = 0
        self.material = None

    def line(self, text):
        self.lines.append(text)
        return self

    def face(self, material, *corners):
        if material != self.material:
            self.line('usemtl ' + material)
            self.material = material
        for x, y, z, u, v in corners:
            self.line('v %.6f %.6f %.6f' % (x, y, z)).line('vt %.6f %.6f' % (u, v))
        n = len(corners)
        self.line('f ' + ' '.join('%d/%d' % (self.v + i + 1, self.vt + i + 1) for i in range(n)))
        self.v += n
        self.vt += n
        return self

    def box(self, material, x0, y0, z0, x1, y1, z1, triangles=False):
        for corners in (((x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)), ((x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)),
                        ((x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)), ((x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)),
                        ((x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)), ((x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1))):
            c = [p + uv for p, uv in zip(corners, ((0, 0), (1, 0), (1, 1), (0, 1)))]
            if triangles:
                self.face(material, c[0], c[1], c[2]).face(material, c[0], c[2], c[3])
            else:
                self.face(material, *c)
        return self


def wedge():
    o = Obj()
    o.face('side', (0, 0, 1, 0, 0), (1, 0, 1, 1, 0), (0, 1, 1, 0, 1))
    o.face('side', (1, 0, 0, 0, 0), (0, 0, 0, 1, 0), (0, 1, 0, 1, 1))
    o.face('top', (1, 0, 1, 0, 0), (1, 0, 0, 1, 0), (0, 1, 0, 1, 1), (0, 1, 1, 0, 1))
    o.face('fixed', (0, 0, 0, 0, 0), (0, 0, 1, 1, 0), (0, 1, 1, 1, 1), (0, 1, 0, 0, 1))
    return o


def prism(sides=8, turn=0.5):
    """The texture is turned on the sides, and the caps have more than four corners once and are cut into triangles once."""
    o = Obj()
    ring = [(0.5 + 0.45 * math.cos(2 * math.pi * i / sides), 0.5 + 0.45 * math.sin(2 * math.pi * i / sides)) for i in range(sides)]
    for i in range(sides):
        (xa, za), (xb, zb) = ring[i], ring[(i + 1) % sides]
        uv = [(0.5 + 0.4 * (a * math.cos(turn) - b * math.sin(turn)), 0.5 + 0.4 * (a * math.sin(turn) + b * math.cos(turn)))
              for a, b in ((0.7, -0.7), (-0.7, -0.7), (-0.7, 0.7), (0.7, 0.7))]
        o.face('side', (xb, 0.1, zb) + uv[0], (xa, 0.1, za) + uv[1], (xa, 0.8, za) + uv[2], (xb, 0.8, zb) + uv[3])
    o.face('top', *[(x, 0.8, z, x, z) for x, z in reversed(ring)])
    for i in range(1, sides - 1):
        o.face('fixed', *[(x, 0.1, z, x, z) for x, z in (ring[0], ring[i], ring[i + 1])])
    return o


def odd():
    o = Obj()
    o.box('side', 0.1, 0.0, 0.1, 0.3, 0.2, 0.3)
    # a color, a line of the texture, a mirrored texture and one that is pulled askew
    o.face('top', (0.4, 0.1, 0.9, 0.3, 0.3), (0.9, 0.1, 0.9, 0.3, 0.3), (0.9, 0.1, 0.4, 0.3, 0.3))
    o.face('top', (0.4, 0.2, 0.9, 0.1, 0.3), (0.9, 0.2, 0.9, 0.8, 0.3), (0.9, 0.2, 0.4, 0.8, 0.3), (0.4, 0.2, 0.4, 0.1, 0.3))
    o.face('side', (0.4, 0.3, 0.9, 1, 0), (0.9, 0.3, 0.9, 0, 0), (0.9, 0.3, 0.4, 0, 1), (0.4, 0.3, 0.4, 1, 1))
    o.face('fixed', (0.4, 0.4, 0.9, 0, 0), (0.9, 0.4, 0.9, 0.7, 0.2), (0.9, 0.4, 0.4, 1, 1), (0.4, 0.4, 0.4, 0.3, 0.8))
    # not flat, so it is folded
    o.face('side', (0.1, 0.5, 0.9, 0, 0), (0.9, 0.5, 0.9, 1, 0), (0.9, 0.9, 0.1, 1, 1), (0.1, 0.5, 0.1, 0, 1))
    # larger than the block
    o.face('top', (-0.7, 0.95, 1.3, 0, 0), (1.6, 0.95, 1.3, 1, 0), (0.4, 0.95, -0.8, 0.5, 1))
    return o


def written_by_hand():
    """No positions in the texture, indices from the end, long lines, a fourth coordinate, faces without a material."""
    return '\n'.join([
        '# comment', 'mtllib  shapes.mtl', 'v 0 0 0', 'v 1 0 0', 'v 1 1 0', 'v 0 1 0', 'f 4 3 2 1', '', 'usemtl top', 's off',
        'v 0 0 1', 'v\t1 0  1', 'v 2 2 2 2', 'v 0 1 1', 'f -4 -3 \\', '-2 -1', 's 1', 'f 5// 1// 2// 6//', ''])


def parts():
    o = Obj()
    o.line('g base').box('side', 0, 0, 0, 1, 0.2, 1)
    o.line('g pole').line('o low').box('top', 0.4, 0.2, 0.4, 0.6, 0.5, 0.6)
    o.line('o high').box('fixed', 0.3, 0.5, 0.3, 0.7, 0.8, 0.7)
    o.line('g base').box('side', 0, 0.8, 0, 1, 1, 1, triangles=True)
    return o


def objects():
    o = Obj()
    o.line('o first').box('side', 0, 0, 0, 0.4, 1, 0.4)
    o.line('g inner').box('top', 0.4, 0, 0, 0.6, 0.5, 0.4)
    o.line('o second').box('fixed', 0.6, 0, 0.6, 1, 1, 1)
    return o


MATERIALS = '''# materials
newmtl side
Kd 1.0 1.0 1.0
map_Kd #side

newmtl top
Kd 0.8 0.5 0.25
Ka 0.1 0.1 0.1
forge_TintIndex 0
map_Kd -s 1 1 1 #top

newmtl fixed
map_Kd mesh:block/c
'''
OTHER_MATERIALS = MATERIALS.replace('#side', 'mesh:block/d').replace('0.8 0.5 0.25', '1 1 1')
OBJ = {'cube': Obj().box('side', 0, 0, 0, 1, 1, 1), 'cube_triangles': Obj().box('side', 0, 0, 0, 1, 1, 1, triangles=True), 'wedge': wedge(),
       'prism': prism(), 'odd': odd(), 'by_hand': written_by_hand(), 'parts': parts(), 'objects': objects()}
TEXTURES = {'side': 'mesh:block/a', 'top': 'mesh:block/b', 'particle': 'mesh:block/a'}


def obj(name, **more):
    return dict({'loader': 'neoforge:obj', 'model': 'mesh:models/obj/%s.obj' % name, 'flip_v': True, 'textures': TEXTURES}, **more)


def elements(**more):
    sides = ('down', 'up', 'north', 'south', 'west', 'east')
    return dict({'textures': TEXTURES, 'elements': [
        {'from': [2, 0, 4], 'to': [10, 6, 16], 'faces': {s: {'texture': '#side'} for s in sides}},
        {'from': [4, 6, 6], 'to': [8, 14, 10], 'rotation': {'origin': [6, 6, 8], 'axis': 'z', 'angle': 22.5},
         'faces': {s: {'texture': '#top', 'uv': [2, 0, 12, 16], 'rotation': 90 if s == 'up' else 0} for s in sides}}]}, **more)


TRANSFORMS = {
    'identity': 'identity',
    'moved': {'translation': [0.25, -0.125, 0.5]},
    'turned': {'rotation': {'y': 30}, 'origin': 'center'},
    'turned_corner': {'rotation': {'x': 20}},
    'turned_twice': {'rotation': [{'x': 30}, {'z': 50}], 'origin': 'corner'},
    'angles': {'rotation': [10, 35, 60], 'origin': 'center'},
    'quaternion': {'left_rotation': [0, 0.3826834, 0, 0.9238795], 'origin': [0.5, 0, 0.5]},
    'small': {'scale': 0.5, 'origin': 'opposing-corner'},
    'all': {'translation': [0.1, 0.2, 0.3], 'rotation': {'z': 40}, 'scale': [1, 0.5, 0.75], 'right_rotation': {'z': -25}, 'origin': 'center'},
    'post': {'scale': [0.5, 1, 1], 'post-rotation': {'y': 45}, 'origin': 'center'},
    'matrix': {'matrix': [[0, 0, 1, 0], [0, 1, 0, 0.1], [-1, 0, 0, 1]]},
    'rows': [[0.5, 0, 0, 0.25], [0, 0.5, 0, 0], [0, 0, 0.5, 0.25]],
    'mirrored': {'scale': [-1, 1, 1], 'origin': 'center'},
}
MODELS = {name: obj(name) for name in OBJ}
MODELS.update({
    'not_flipped': {k: v for k, v in obj('wedge').items() if k != 'flip_v'},
    'other_materials': obj('wedge', mtl_override='other.mtl'),
    'other_materials_full': obj('prism', mtl_override='mesh:models/obj/other.mtl'),
    'child': {'parent': 'mesh:block/parts', 'textures': {'side': 'mesh:block/d'}},
    'hidden': obj('parts', visibility={'base': False}),
    'hidden_object': obj('parts', visibility={'pole/low': False, 'high': False}),
    'hidden_child': {'parent': 'mesh:block/hidden', 'visibility': {'base': True, 'pole': False}},
    'hidden_group': obj('objects', visibility={'first/inner': False}),
    'hidden_first': obj('objects', visibility={'first': False}),
    'loader_object': dict(obj('wedge'), loader={'id': 'neoforge:obj'}),
    'several': {'loader': 'neoforge:composite', 'textures': TEXTURES, 'visibility': {'c': False}, 'children': {
        'a': obj('wedge', transform=TRANSFORMS['small']), 'b': elements(transform=TRANSFORMS['moved']), 'c': obj('cube')},
        'transform': TRANSFORMS['turned']},
    'several_child': {'parent': 'mesh:block/several', 'visibility': {'a': False, 'c': True}},
    'several_named': {'loader': 'neoforge:composite', 'textures': TEXTURES, 'children': {
        'a': {'parent': 'mesh:block/hidden'}, 'b': {'parent': 'mesh:block/elements_turned', 'textures': {'side': 'mesh:block/d'}}}},
    'separate': {'loader': 'neoforge:separate_transforms', 'textures': TEXTURES, 'base': obj('objects', transform=TRANSFORMS['angles']),
                 'perspectives': {'gui': obj('cube')}},
    'elements': elements(),
    'moved_child': {'parent': 'mesh:block/elements_all', 'transform': TRANSFORMS['small']},
    'inherited_transform': {'parent': 'mesh:block/elements_all', 'textures': {'side': 'mesh:block/c'}},
})
for name, transform in TRANSFORMS.items():
    MODELS['elements_' + name] = elements(transform=transform)
    MODELS['obj_' + name] = obj('wedge', transform=transform)


def main(out):
    def write(path, data):
        path = os.path.join(out, 'assets', 'mesh', path)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'wb') as f:
            f.write(data if isinstance(data, bytes) else data.encode())

    for t in 'abcd':
        write('textures/block/%s.png' % t, ruler('mesh:block/' + t))
    write('models/obj/shapes.mtl', MATERIALS)
    write('models/obj/other.mtl', OTHER_MATERIALS)
    for name, content in OBJ.items():
        write('models/obj/%s.obj' % name, content if isinstance(content, str) else '\n'.join(content.lines) + '\n')
    turns = [(0, 0), (90, 0), (0, 90), (270, 180)]
    for name, model in MODELS.items():
        write('models/block/%s.json' % name, json.dumps(model, separators=(',', ':')))
        variants = {'x=%d,y=%d' % (x, y): dict({'model': 'mesh:block/' + name}, **({'x': x} if x else {}), **({'y': y} if y else {}))
                    for x, y in (turns if name in OBJ or name.startswith('several') else turns[:1] + turns[3:])}
        write('blockstates/%s.json' % name, json.dumps({'variants': variants}, separators=(',', ':')))


if __name__ == '__main__':
    main(sys.argv[1])
