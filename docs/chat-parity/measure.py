"""Read-only measurements of the original PNG screenshots from ChatParity344.
Run with python measure.py *.png in a Python environment with Pillow installed.
Coordinates are zero-based pixels with inclusive end points.
"""
from PIL import Image
import sys, os, itertools, collections

def runs(items, minimum):
    i = 0
    for value, group in itertools.groupby(items):
        count = sum(1 for _ in group)
        if count >= minimum:
            yield (i, i+count-1, value)
        i += count

for name in sys.argv[1:]:
    im = Image.open(name).convert("RGB")
    assert im.size == (720,1600)
    sample = im.getpixel
    print(os.path.basename(name), "background", bytes(sample((3,550))).hex())
    # Scan the first message region for the user bubble's largest flat fill,
    # excluding the background. The widest horizontal extent ignores text.
    bg = sample((3,550))
    counter = collections.Counter(sample((x,y)) for x in range(12,709) for y in range(205,362))
    counter.pop(bg,None)
    bubble = counter.most_common(1)[0][0]
    mask = [(x,y) for y in range(195,362) for x in range(720) if sample((x,y)) == bubble]
    xs,ys = zip(*mask)
    print("first bubble",bytes(bubble).hex(),min(xs),max(xs),min(ys),max(ys))
    # At x=35 (8dp from the left edge), read solid bands in the recap and
    # composer area. A min length excludes the thin borders and text.
    print("x35",[(a,b,bytes(c).hex()) for a,b,c in runs((sample((35,y)) for y in range(1600)),12) if b>1310])
    # On the middle row of the collapsed recap, find the outer border edges.
    side = [x for x in range(720) if sample((x,1385)) != bg]
    print("recap edges",min(side),max(side))
    # First rows with non-background pixels in the second user bubble.
    rows = [y for y in range(515,990) if sample((64,y)) == bubble or sample((654,y)) == bubble]
    if rows: print("second bubble", min(rows), max(rows))
