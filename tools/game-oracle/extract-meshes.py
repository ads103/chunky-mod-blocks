#!/usr/bin/env python3
"""Copies what is needed to compare the 3D models of a mod pack (see compare-meshes.sh) to <out>/assets.

These are the block states, the models and the OBJ files of all mods that have an OBJ file, a "transform" or a
"visibility" in a model. Instead of the textures there are rulers: red and green say where a pixel is, blue says which
texture it is.

usage: extract-meshes.py <mods folder> <Minecraft client jar> <out>
"""
import io
import os
import re
import sys
import zipfile

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
ruler = __import__('make-mesh-pack').ruler

FILE = re.compile(r'assets/([a-z0-9_.-]+)/(models|blockstates|textures)/([a-z0-9_.-]+/)*[a-z0-9_.-]+\.(json|obj|mtl|png)')


def scan(archive, index, name, depth=0):
    """For a file that several mods have the first one counts. Mods can have other mods in them."""
    for path in archive.namelist():
        if FILE.fullmatch(path) and '..' not in path:
            index.setdefault(path, archive)
        elif path.endswith('.jar') and depth < 3:
            scan_file(io.BytesIO(archive.read(path)), index, name + '/' + path, depth + 1)


def scan_file(file, index, name, depth=0):
    try:
        scan(zipfile.ZipFile(file), index, name, depth)
    except zipfile.BadZipFile as e:
        print('can not read', name, e, file=sys.stderr)


def main(mods, minecraft, out):
    index = {}
    for name in sorted(os.listdir(mods)):
        if name.endswith('.jar'):
            scan_file(os.path.join(mods, name), index, name)
    scan_file(minecraft, index, minecraft)

    used = {'minecraft'}
    for path, archive in index.items():
        if '/models/' in path and path.endswith('.json'):
            model = archive.read(path)
            if b'.obj' in model or b'"transform"' in model or b'"visibility"' in model:
                used.add(path.split('/')[1])
    written = 0
    for path, archive in index.items():
        namespace, kind, rest = path.split('/', 3)[1:]
        if namespace not in used or kind == 'blockstates' and namespace == 'minecraft':
            continue
        target = os.path.join(out, path)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, 'wb') as f:
            f.write(ruler(namespace + ':' + rest[:-4]) if path.endswith('.png') else archive.read(path))
        written += 1
    print('%d files of %s' % (written, ', '.join(sorted(used))))


if __name__ == '__main__':
    main(*sys.argv[1:4])
