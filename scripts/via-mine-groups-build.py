"""Prepare an isolated QA page from the exact reviewed WEB 1.2.4 snapshot."""
import argparse
import hashlib
import json
import pathlib
import shutil
import tempfile

MANIFEST_SHA = "452cb67d0e680d5277829924c7e4cab444eefada1f28c8dc37a9cf59b5caa45a"
ROOT = pathlib.Path(__file__).resolve().parents[1]


def inventory(root):
    files = {}
    for path in root.rglob("*"):
        if path.is_symlink():
            raise ValueError("Symbolic links are not allowed")
        if path.is_file():
            files[path.relative_to(root).as_posix()] = hashlib.sha256(path.read_bytes()).hexdigest()
    return files


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError("Expected source anchor not found exactly once")
    return text.replace(old, new, 1)


def prepare(snapshot, output):
    snapshot = snapshot.resolve(strict=True)
    output = output.resolve()
    if output == snapshot or snapshot in output.parents or output in snapshot.parents:
        raise ValueError("Output must be separate from the snapshot")
    manifest = (snapshot / "manifest.json").read_bytes()
    if hashlib.sha256(manifest).hexdigest() != MANIFEST_SHA:
        raise ValueError("Unexpected snapshot manifest")
    expected = json.loads(manifest)["assetHashes"]
    source = snapshot / "assets"
    if len(expected) != 99 or inventory(source) != expected:
        raise ValueError("Snapshot inventory differs from the reviewed manifest")
    app = (source / "via123-app.js").read_text()
    app = replace_once(app, " const displayRows=()=>{", " const mineGroups=window.ViaMineGroups(tabs,container,()=>displayRows());\n const displayRows=()=>{")
    app = replace_once(app, """'<div class="via-booking-card__bottom"><span>'+esc(fmtDate(b.date))""", """'<div class="via-booking-card__bottom"><span>'+esc(mineGroups.dateText(b.date,fmtDate))""")
    app = replace_once(app, "  const selected=mineTab==='active'?active:history;", "  const selected=mineGroups.order(mineTab==='active'?active:history,mineTab);")
    app = replace_once(app, "container.innerHTML=page.length?page.map(item).join(''):", "container.innerHTML=page.length?mineGroups.render(page,item):")
    app = replace_once(app, "  more?.classList.toggle('hidden',selected.length<=mineLimit);", "  mineGroups.listen();\n  more?.classList.toggle('hidden',selected.length<=mineLimit);")
    html = (source / "mis-reservas.html").read_text()
    html = replace_once(html, '<script src="./via123-app.js"></script>', '<script src="./via-mine-groups.js"></script><script src="./via123-app-groups-qa.js"></script>')
    html = replace_once(html, '</head>', '<link rel="stylesheet" href="./via-mine-groups.css"></head>')
    additions = {
        "mis-reservas-agrupadas-qa.html": html.encode(),
        "via123-app-groups-qa.js": app.encode(),
        "via-mine-groups.js": (ROOT / "web/mine-groups/groups.js").read_bytes(),
        "via-mine-groups.css": (ROOT / "web/mine-groups/groups.css").read_bytes(),
    }
    if set(additions) & expected.keys():
        raise ValueError("QA filenames collide with original assets")
    if output.exists():
        desired = dict(expected)
        desired.update({name: hashlib.sha256(data).hexdigest() for name, data in additions.items()})
        if inventory(output) != desired:
            raise ValueError("Existing output differs from the expected candidate")
        return
    with tempfile.TemporaryDirectory(prefix=".via-mine-", dir=output.parent) as temp:
        candidate = pathlib.Path(temp) / "candidate"
        shutil.copytree(source, candidate)
        if inventory(candidate) != expected:
            raise ValueError("Snapshot changed during copying")
        for name, data in additions.items():
            (candidate / name).write_bytes(data)
        desired = dict(expected)
        desired.update({name: hashlib.sha256(data).hexdigest() for name, data in additions.items()})
        if inventory(candidate) != desired:
            raise ValueError("Candidate inventory differs from the expected files")
        candidate.rename(output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("snapshot", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    args = parser.parse_args()
    prepare(args.snapshot, args.output)
