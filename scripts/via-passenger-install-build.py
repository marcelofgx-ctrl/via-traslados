"""Apply a narrow installation-only patch to a verified passenger site."""
import json
from pathlib import Path

ASSETS = ('via-install-v122.js', 'via-pwa-192.png', 'via-pwa-512.png')


def replace_once(text, old, new):
    assert text.count(old) == 1, old
    return text.replace(old, new)


def build(candidate):
    source = Path(__file__).resolve().parents[1] / 'web' / 'passenger-install'
    for name in ASSETS:
        with (candidate / name).open('xb') as dest:
            dest.write((source / name).read_bytes())

    index = candidate / 'index.html'
    html = index.read_text()
    for old, new in [
        ('<meta name="via-release-version" content="30.1">', '<meta name="via-release-version" content="1.2.2">'),
        ('aria-label="Versión 1.1.0"', 'aria-label="Versión 1.2.2"'),
        ('id="via-visible-web-version">V1.2.1', 'id="via-visible-web-version">V1.2.2'),
        ('</head>', '<link rel="apple-touch-icon" href="./via-pwa-192.png">'
                    '<script defer src="./via-install-v122.js"></script></head>')
    ]:
        html = replace_once(html, old, new)
    index.write_text(html)

    manifest = candidate / 'manifest.webmanifest'
    data = json.loads(manifest.read_text())
    assert data['start_url'] == './index.html' and data['scope'] == './' and data['display'] == 'standalone'
    # Keep the existing install identity. Self-reference enables supported installation checks.
    data.update(name='Vía Traslados', short_name='Vía Traslados', lang='es-UY',
                description='Reservá y consultá tus traslados privados programados.',
                theme_color='#075a50', background_color='#f4f7f5',
                related_applications=[{'platform': 'webapp', 'url': '/manifest.webmanifest'}],
                prefer_related_applications=False,
                icons=[{'src': './via-pwa-%s.png' % size, 'type': 'image/png',
                        'sizes': f'{size}x{size}', 'purpose': 'any maskable'} for size in (192, 512)])
    manifest.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n')

    sw = candidate / 'sw.js'
    js = replace_once(sw.read_text(), 'via-traslados-v1.2.1-guest-quote-canonical-v2',
                      'via-traslados-v1.2.2-passenger-install')
    js = replace_once(js, 'const ASSETS=[', 'const ASSETS=[' + ''.join(f"'./{n}'," for n in ASSETS))
    sw.write_text(js)
    return ['index.html', 'manifest.webmanifest', 'sw.js', *ASSETS]
