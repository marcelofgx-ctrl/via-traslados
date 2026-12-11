"""Build a private staging directory from an explicitly selected, verified inventory."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
CHUNK = 16 * 1024 * 1024
CERT = '08f89cc2cb1352a1f04a5024d72a98cfc067840c9117591d8998ec11ba975994'
PACKAGE = 'uy.viatraslados.conductor.production'
NAME = re.compile(r'via-traslados-conductor-v([1-9][0-9]*)(?:-recovery([1-9][0-9]*))?\.apk')


def check_metadata(apk, row, tools):
    certificate = subprocess.check_output([tools / 'apksigner', 'verify', '--verbose', '--print-certs', apk], text=True)
    if ('Verified using v3 scheme (APK Signature Scheme v3): true' not in certificate.splitlines()
            or 'Signer #1 certificate SHA-256 digest: ' + CERT not in certificate.splitlines()):
        raise ValueError('Production signature mismatch: ' + apk.name)
    badging = subprocess.check_output([tools / 'aapt', 'dump', 'badging', apk], text=True)
    wanted = f"package: name='{PACKAGE}' versionCode='{row['code']}' versionName='{row['version']}'"
    if not badging.startswith(wanted + ' ') or not {"sdkVersion:'28'", "targetSdkVersion:'35'"}.issubset(badging.splitlines()):
        raise ValueError('Package identity or SDK mismatch: ' + apk.name)


def stage(rows, source, output, tools):
    if not rows or not isinstance(rows, list):
        raise ValueError('Expected complete desired inventory')
    if output.exists():
        raise FileExistsError(output)
    legacy_public = json.loads((ROOT / 'releases/android/legacy-public.json').read_text())
    codes = set()
    manifest = {}
    with tempfile.TemporaryDirectory(dir=output.parent) as temporary:
        root = Path(temporary) / 'stage'
        assets = root / 'assets'
        assets.mkdir(parents=True, mode=0o700)
        for row in rows:
            name = row['name']
            match = NAME.fullmatch(name)
            if not match or name in manifest or type(row['code']) is not int or row['code'] <= 0 or row['code'] in codes:
                raise ValueError('Invalid or duplicate APK identity')
            if type(row['private']) is not bool or (not row['private'] and legacy_public.get(name) != row['sha256']):
                raise ValueError('Missing or inconsistent privacy metadata')
            if match[2] and int(match[2]) != row['code']:
                raise ValueError('Recovery code mismatch')
            if not re.fullmatch('[a-f0-9]{64}', row['sha256']) or type(row['bytes']) is not int or row['bytes'] <= 0:
                raise ValueError('Missing approved digest or size')
            apk = source / name
            if apk.is_symlink() or not apk.is_file() or apk.stat().st_size != row['bytes']:
                raise ValueError('Missing or changed APK: ' + name)
            check_metadata(apk, row, tools)
            digest = hashlib.sha256()
            parts = []
            with apk.open('rb') as stream:
                while block := stream.read(CHUNK):
                    digest.update(block)
                    part = f'{name}.part{len(parts)}'
                    (assets / part).write_bytes(block)
                    parts.append(part)
            if digest.hexdigest() != row['sha256']:
                raise ValueError('Signed bytes differ from approved digest: ' + name)
            codes.add(row['code'])
            manifest[name] = dict(sha=row['sha256'], size=row['bytes'], chunk=CHUNK, parts=parts, private=row['private'])
        (root / 'manifest.json').write_text(json.dumps(manifest, sort_keys=True))
        shutil.copyfile(ROOT / 'scripts/v138-private-download-worker.mjs', root / 'worker.mjs')
        config = dict(name='via-traslados-apk-v129', main='worker.mjs', compatibility_date='2026-11-10',
                      workers_dev=True, assets=dict(directory='./assets', binding='ASSETS', run_worker_first=True))
        (root / 'wrangler.jsonc').write_text(json.dumps(config))
        subprocess.run(['node', ROOT / 'scripts/apk-verify-origin.cjs', root], check=True)
        root.rename(output)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ['inventory', 'source', 'output', 'android_tools']:
        parser.add_argument(field, type=Path)
    args = parser.parse_args()
    os.umask(0o077)
    stage(json.loads(args.inventory.read_text()), args.source, args.output, args.android_tools)
