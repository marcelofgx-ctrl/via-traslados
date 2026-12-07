"""Stage the completion patch on an exported Worker package with a trusted manifest."""
import argparse
import hashlib
import json
import pathlib
import runpy
import shutil
import subprocess
import tempfile

CHANGED = {"assets/app.js", "assets/reserva.html", "assets/mis-reservas.html", "assets/sw.js"}


def inventory(root):
    entries = {}
    for path in root.rglob("*"):
        if path.is_symlink():
            raise ValueError(f"El paquete contiene un enlace simbólico: {path.relative_to(root)}")
        if path.is_file():
            with path.open("rb") as stream:
                entries[path.relative_to(root).as_posix()] = hashlib.file_digest(stream, "sha256").hexdigest()
        elif not path.is_dir():
            raise ValueError(f"Entrada no admitida: {path.relative_to(root)}")
    return entries


def prepare(source, manifest, output):
    source = source.resolve(strict=True)
    output = output.resolve()
    if output.exists() or source == output or source in output.parents:
        raise ValueError("El destino debe ser nuevo y estar fuera del paquete de origen")
    expected = manifest["hashes"]
    if not CHANGED <= expected.keys() or set(expected) <= CHANGED:
        raise ValueError("Se requiere un manifiesto del paquete completo")
    if not any(name in expected for name in ("wrangler.json", "wrangler.jsonc", "wrangler.toml")):
        raise ValueError("El manifiesto debe incluir la configuración del Worker")
    if not (expected.keys() - CHANGED - {"wrangler.json", "wrangler.jsonc", "wrangler.toml"}):
        raise ValueError("Faltan archivos del Worker y recursos adicionales")
    if inventory(source) != expected:
        raise ValueError("El inventario o los hashes difieren del manifiesto de origen")

    with tempfile.TemporaryDirectory(prefix=".via-web-", dir=output.parent) as tmp:
        candidate = pathlib.Path(tmp) / "package"
        shutil.copytree(source, candidate)
        if inventory(candidate) != expected:
            raise ValueError("El origen cambió durante la copia")
        apply = runpy.run_path(str(pathlib.Path(__file__).with_name("via-v131-passenger-web-patch.py")))["apply"]
        apply(candidate / "assets")
        actual = inventory(candidate)
        modified = {name for name in actual if actual[name] != expected.get(name)}
        if actual.keys() != expected.keys() or modified != CHANGED:
            raise ValueError(f"Cambios de recursos inesperados: {sorted(modified)}")
        for name in ("app.js", "sw.js"):
            subprocess.run(["node", "--check", str(candidate / "assets" / name)], check=True)
        candidate.rename(output)
    return {"source_version": manifest["worker_version"], "modified": sorted(modified), "hashes": actual}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=pathlib.Path, help="paquete íntegro exportado de la versión activa")
    parser.add_argument("manifest", type=pathlib.Path, help="manifiesto confiable separado del paquete")
    parser.add_argument("output", type=pathlib.Path, help="destino nuevo para el candidato")
    parser.add_argument("--active-version", required=True, help="versión activa verificada por el operador")
    args = parser.parse_args()
    manifest = json.loads(args.manifest.read_text())
    if manifest.get("worker_version") != args.active_version:
        parser.error("El manifiesto corresponde a otra versión")
    print(json.dumps(prepare(args.source, manifest, args.output), indent=2, sort_keys=True))
