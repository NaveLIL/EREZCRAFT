from pathlib import Path
import re,zipfile
ROOT=Path(__file__).resolve().parents[2]
cp=re.search(r'-cp "([^"]+)"',(ROOT/'.verification/rd01-native-r2/javac.args').read_text()).group(1)
for p in map(Path,cp.split(';')):
 if p.is_file() and p.suffix=='.jar':
  with zipfile.ZipFile(p) as z:
   names=[n for n in z.namelist() if any(k in n for k in ['VertexBufferWriter.class','VertexFormatDescription.class','VertexFormatRegistry.class','NormI8.class'])]
   if names:print(str(p)+'\n'+'\n'.join(names))
