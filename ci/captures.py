"""Affiche dans le journal des vignettes des captures de l'émulateur (fichiers de test uniquement)."""
import base64, glob, io
from PIL import Image
for f in sorted(glob.glob("captures/*.png")):
    i = Image.open(f).convert("RGB"); i.thumbnail((400, 900)); b = io.BytesIO(); i.save(b, "JPEG", quality=60)
    print("IMG", f.split("/")[-1], base64.b64encode(b.getvalue()).decode())
