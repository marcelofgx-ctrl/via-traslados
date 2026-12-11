"""Inspect the approved encrypted pair on a protected runner. Output metadata only."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CERT = '08f89cc2cb1352a1f04a5024d72a98cfc067840c9117591d8998ec11ba975994'
OLD = 'bfe8351c4304725482551fafa1eef7257a1e6565bd316c59b0ee51c1b24c485d'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def inspect(record, archive, target):
    version = record['version']
    require(re.fullmatch(r'0\.\d+\.\d+\.\d+', version), 'Invalid ordinary version')
    tag = 'v' + version[2:].replace('.', '')
    with archive.open('rb') as f:
        require(hashlib.file_digest(f, 'sha256').hexdigest() == record['artifactDigest'], 'Encrypted archive digest mismatch')
    with zipfile.ZipFile(archive) as zipped:
        require(zipped.namelist() == [tag + '-signed.via'], 'Unexpected envelope contents')
        envelope = Path(zipped.extract(zipped.namelist()[0], target))
    plaintext = target / 'pair.tar'
    subprocess.run(['node', ROOT / 'scripts/v139-artifact-envelope.cjs', 'decrypt', envelope, plaintext], check=True)
    tools = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0'
    result = []
    with tarfile.open(plaintext, 'r:') as bundle:
        for code, name, release_version, expected in [
                (record['code'], tag, version, record['sha256']),
                (record['recoveryCode'], tag + '-recovery' + str(record['recoveryCode']), record['recoveryVersion'], record['recoverySha256'])]:
            filename = 'via-traslados-conductor-' + name + '.apk'
            entries = [m for m in bundle.getmembers() if m.name in (filename, './' + filename)]
            require(len(entries) == 1 and entries[0].isreg(), 'Missing immutable APK')
            apk = target / filename
            digest = hashlib.sha256()
            with bundle.extractfile(entries[0]) as src, apk.open('xb') as dst:
                while block := src.read(1024 * 1024):
                    digest.update(block)
                    dst.write(block)
            require(digest.hexdigest() == expected and apk.stat().st_size == entries[0].size, 'Signed APK hash or size mismatch')
            badging = subprocess.check_output([tools / 'aapt', 'dump', 'badging', apk], text=True)
            identity = f"package: name='uy.viatraslados.conductor.production' versionCode='{code}' versionName='{release_version}'"
            require(badging.startswith(identity + ' ') and {"sdkVersion:'28'", "targetSdkVersion:'35'"} <= set(badging.splitlines()), 'APK identity or SDK mismatch')
            signer = tools / 'apksigner'
            certs = subprocess.check_output([signer,'verify','--verbose','--print-certs',apk],text=True).lower().splitlines()
            require('signer #1 certificate sha-256 digest: ' + CERT in certs and 'verified using v3 scheme (apk signature scheme v3): true' in certs, 'APK signature mismatch')
            lineage = subprocess.check_output([signer,'lineage','--in',apk,'--print-certs'],text=True).lower()
            require(OLD in lineage and CERT in lineage, 'Unexpected signing lineage')
            result.append(dict(code=code, version=release_version, bytes=apk.stat().st_size, sha256=expected, name=filename, private=True))
    return result


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('record', type=Path)
    parser.add_argument('archive', type=Path)
    args = parser.parse_args()
    os.umask(0o077)
    with tempfile.TemporaryDirectory() as staging:
        print(json.dumps(inspect(json.loads(args.record.read_text()), args.archive, Path(staging)), indent=2))
