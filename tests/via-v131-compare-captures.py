"""Combine the prior QA capture and the candidate at a common display width."""

from pathlib import Path

from PIL import Image, ImageDraw

WIDTH = 412
HEADER = 38
GAP = 12
for night, theme in (("no", "claro"), ("yes", "oscuro")):
    for name in ("geo-dashboard", "geo-policy", f"admin-detail-{'dark' if night == 'yes' else 'light'}"):
        filename = f"{name}-{night}.png"
        panels = []
        for directory in ("visual-baseline", "visual-qa"):
            with Image.open(Path(directory) / filename) as image:
                height = round(image.height * WIDTH / image.width)
                panels.append(image.convert("RGB").resize((WIDTH, height), Image.Resampling.LANCZOS))
        comparison = Image.new("RGB", (WIDTH * 2 + GAP, HEADER + max(panel.height for panel in panels)), "#172a32")
        draw = ImageDraw.Draw(comparison)
        for index, (panel, label) in enumerate(zip(panels, ("QA anterior", "Candidato"))):
            x = index * (WIDTH + GAP)
            draw.text((x + GAP, 12), f"{label} · modo {theme}", fill="white")
            comparison.paste(panel, (x, HEADER))
        comparison.save(Path("visual-qa") / f"comparativa-{filename}")
