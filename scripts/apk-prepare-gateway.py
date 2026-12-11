"""Update the release gateway inside the verified deployed API bundle."""
import argparse
import hashlib
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]


def embedded(path):
    source = re.sub(r'^export (?=(?:async )?function )', '', path.read_text(), flags=re.M)
    if re.search(r'^\s*(?:import|export)\s', source, flags=re.M):
        raise ValueError('Unexpected module dependency')
    return source


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('live_bundle', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('expected_sha256')
    args = parser.parse_args()
    raw = args.live_bundle.read_bytes()
    if hashlib.sha256(raw).hexdigest() != args.expected_sha256:
        raise ValueError('Active bundle digest changed')
    source = raw.decode('utf-8')
    previous = embedded(ROOT / 'backend/private-apk-v145.js')
    current = embedded(ROOT / 'backend/private-apk.js')
    if source.count(current) == 1 and previous not in source:
        result = source
    elif source.count(previous) == 1 and current not in source:
        result = source.replace(previous, current, 1)
    else:
        raise ValueError('Ambiguous or unsupported live gateway')
    with args.output.open('xb') as out:
        out.write(result.encode('utf-8'))
