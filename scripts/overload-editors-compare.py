"""Compare the direct overload-editor client probe's GUI-local crops (Pillow already installed)."""
from pathlib import Path
import json
import math
from PIL import Image, ImageChops, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
BEFORE = ROOT / 'build/overload-editors-before/client/screenshots'
AFTER = ROOT / 'build/overload-editors-after/client/screenshots'
OUT = ROOT / 'build/overload-editors-after/visual-comparison'
OUT.mkdir(parents=True, exist_ok=True)
results = []
for source in sorted(BEFORE.glob('*.png')):
    target = AFTER / source.name
    if not target.exists():
        continue
    page = 'encoder' if source.name.startswith('encoder') else 'workbench'
    scale = int(source.stem.rsplit('scale', 1)[1])
    height = 191 if page == 'encoder' else 245
    a, b = Image.open(source).convert('RGB'), Image.open(target).convert('RGB')
    assert a.size == b.size, (source.name, a.size, b.size)
    left = ((math.ceil(a.width / scale) - 176) // 2) * scale
    top = ((math.ceil(a.height / scale) - height) // 2) * scale
    box = (left, top, left + 176 * scale, top + height * scale)
    a, b = a.crop(box), b.crop(box)
    diff = ImageChops.difference(a, b)
    raw = sum(pixel != (0, 0, 0) for pixel in diff.getdata())
    # Item renderers (including enchanted patterns/core/modules) animate independently of layout.
    mask = Image.new('L', a.size, 255)
    draw = ImageDraw.Draw(mask)
    positions = ([(17, 21), (17, 69)] + [(60, 23 + r * 22) for r in range(3)]) if page == 'encoder' else (
        [(13, 20), (13, 48), (13, 74)] + [(44, 60 + r * 17) for r in range(5)])
    for x, y in positions:
        draw.rectangle((x * scale, y * scale, (x + 17) * scale - 1, (y + 17) * scale - 1), fill=0)
    stable = Image.composite(diff, Image.new('RGB', a.size), mask)
    count = sum(pixel != (0, 0, 0) for pixel in stable.getdata())
    comparison = Image.new('RGB', (a.width * 3, a.height))
    comparison.paste(a, (0, 0)); comparison.paste(b, (a.width, 0))
    comparison.paste(diff.point(lambda v: min(255, v * 4)), (a.width * 2, 0))
    comparison.save(OUT / source.name)
    results.append({'image': source.name, 'crop': box, 'rawDifferentPixels': raw,
                    'stableDifferentPixels': count, 'stableDifferenceBox': stable.getbbox(),
                    'expectedBehaviorDifference': source.name == 'workbench-scrolled-scale2.png'})
(OUT / 'result.json').write_text(json.dumps(results, indent=2), encoding='utf-8')
print(json.dumps(results, indent=2))
