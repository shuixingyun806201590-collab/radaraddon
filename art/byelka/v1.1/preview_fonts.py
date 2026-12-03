from pathlib import Path
import os
from PIL import ImageFont
def preview_font(size):
    paths = [os.environ.get("BYELKA_PREVIEW_FONT", ""), "C:/Windows/Fonts/msyh.ttc",
             "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"]
    for name in paths:
        if name and Path(name).is_file():
            return ImageFont.truetype(name, size)
    return ImageFont.load_default(size=size)
