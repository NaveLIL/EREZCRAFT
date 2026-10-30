"""Prepare verified CC0 palettes for the game and the authored Blender scene."""
from pathlib import Path
import json,subprocess
ROOT=Path(__file__).resolve().parents[1]
PROJECT=Path('D:/repos/Blender/creations/31_eitan_apc')
palette=json.loads((PROJECT/'source/eitan_E01.json').read_text())['palette']
metal={'olive','olive_light','olive_dark','steel','floor','ivory','equipment'}
entries=[f"{name}:{color[1:]}:{'cloth' if name=='seat_pad' else 'metal' if name in metal else 'flat'}" for name,color in palette.items()]
java=ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/java.exe'
subprocess.run([str(java),str(ROOT/'tools/GenerateEitanMaterialPalettes.java'),str(PROJECT),*entries],cwd=ROOT,check=True)
