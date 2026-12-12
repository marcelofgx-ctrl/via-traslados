"""Construct the full Workers Static Assets manifest while staging only new, verified APK parts."""
import argparse
import hashlib
import json
from pathlib import Path
import re

HEX32 = re.compile(r'[0-9a-f]{32}')
HEX64 = re.compile(r'[0-9a-f]{64}')
APK = re.compile(r'via-traslados-conductor-v[1-9][0-9]*(?:-recovery[1-9][0-9]*)?\.apk')
ROOT = Path(__file__).resolve().parents[1]


def verify_entry(name, item, assets, public):
    if not APK.fullmatch(name) or not HEX64.fullmatch(item['sha']):
        raise ValueError('Invalid APK identity')
    if type(item.get('private')) is not bool or (not item['private'] and public.get(name) != item['sha']):
        raise ValueError('Unapproved public file')
    size, chunk = item['size'], item['chunk']
    if type(size) is not int or type(chunk) is not int or not 0 < chunk <= 16*1024*1024 or size <= 0:
        raise ValueError('Invalid part dimensions')
    count = (size + chunk - 1) // chunk
    if len(item['parts']) != count:
        raise ValueError('Incomplete APK')
    for i, part in enumerate(item['parts']):
        if part != f'{name}.part{i}':
            raise ValueError('Unexpected part name')
        info = assets['/' + part]
        if not HEX32.fullmatch(info['hash']) or info['size'] != min(chunk,size - i*chunk):
            raise ValueError('Unverified part index')


def combine(previous, staged, public):
    inventory = dict(previous['packages'])
    assets = dict(previous['assets'])
    for name, item in inventory.items():
        verify_entry(name, item, assets, public)
    if set(assets) != {'/'+p for entry in inventory.values() for p in entry['parts']}:
        raise ValueError('Previous index contains unmapped assets')
    current = json.loads((staged / 'manifest.json').read_text())
    if not current:
        raise ValueError('Empty stage')
    for name, item in current.items():
        if not APK.fullmatch(name):
            raise ValueError('Invalid staged APK name')
        if name in inventory and inventory[name] != item:
            raise ValueError('Immutable APK identity conflict')
        full = hashlib.sha256()
        computed = {}
        for i, part in enumerate(item['parts']):
            if part != f'{name}.part{i}':
                raise ValueError('Invalid staged part name')
            file = staged / 'assets' / part
            if file.is_symlink() or not file.is_file():
                raise ValueError('Missing staged part')
            digest = hashlib.sha256()
            with file.open('rb') as stream:
                while block := stream.read(1024*1024):
                    full.update(block)
                    digest.update(block)
            key = '/' + part
            # Provider identifiers use 32 hexadecimal characters. The full APK retains its signed SHA-256.
            info = {'hash':digest.hexdigest()[:32], 'size':file.stat().st_size}
            if key in assets and assets[key] != info:
                raise ValueError('Immutable part identity conflict')
            computed[key] = info
        if full.hexdigest() != item['sha']:
            raise ValueError('Staged signed APK digest mismatch')
        verify_entry(name,item,computed,public)
        inventory[name] = item
        assets.update(computed)
    return {'packages':inventory,'assets':assets}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('previous_index', type=Path)
    parser.add_argument('staged', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    public = json.loads((ROOT / 'releases/android/legacy-public.json').read_text())
    result = combine(json.loads(args.previous_index.read_text()), args.staged, public)
    with args.output.open('x') as out:
        json.dump(result,out,sort_keys=True,separators=(',',':'))
