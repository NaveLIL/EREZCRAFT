from pathlib import Path
import hashlib
import json
import os
import subprocess
import tempfile
import zipfile


root = Path(__file__).resolve().parents[2]
source = root / "integrations/social/src/main"
stage = root / ".verification/port-market/social"
mods = root / ".verification/family-release59/source/mods"
java = next((root / ".verification/toolchain").glob("jdk-*/bin/javac.exe"))
legacy = root / ".verification/create-expansion-r1/compile-classpath.txt"
required = [next(mods.glob(f"{mod}-*.jar")) for mod in ("interstice", "couplesmod", "lightmanscurrency", "sable")]
classpath = os.pathsep.join([*(path.as_posix() for path in required), legacy.read_text(encoding="utf-8").strip()])

stage.mkdir(parents=True, exist_ok=True)
artifact = stage / "erez-social-0.1.1.jar"
with tempfile.TemporaryDirectory(prefix="build-", dir=stage) as temporary:
    work = Path(temporary)
    classes = work / "classes"
    classes.mkdir()
    arguments = ["-proc:none", "-encoding", "UTF-8", "-cp", f'"{classpath}"', "-d", f'"{classes.as_posix()}"']
    arguments.extend(f'"{path.as_posix()}"' for path in sorted((source / "java").rglob("*.java")))
    args = work / "compile.args"
    args.write_text("\n".join(arguments) + "\n", encoding="utf-8")
    subprocess.run([str(java), f"@{args}"], cwd=root, check=True)
    output = work / artifact.name
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as jar:
        for tree in (classes, source / "resources"):
            for path in sorted(tree.rglob("*")):
                if path.is_file():
                    jar.write(path, path.relative_to(tree).as_posix())
    output.replace(artifact)
print(json.dumps({"jar": artifact.as_posix(), "sha256": hashlib.sha256(artifact.read_bytes()).hexdigest()}))
