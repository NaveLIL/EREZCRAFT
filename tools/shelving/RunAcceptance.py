"""Exercise the new storage menus and their cold persistence on a local NeoForge server."""

import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / "tools/ntm-course"))
from RunExport import DEFAULT_JAVA, DEFAULT_RUNTIME, prepare, quote, sha


def build_fixture(work, profile):
    classes = work / "classes"
    classes.mkdir()
    classpath = (DEFAULT_RUNTIME / "classpath-args.txt").read_text(encoding="utf-8").splitlines()[1].strip('"')
    args = work / "javac.args"
    args.write_text("\n".join([
        "-proc:none", "-encoding", "UTF-8", "-cp", quote(classpath), "-d", quote(classes),
        quote(HERE / "ShelvingAcceptance.java"),
    ]) + "\n", encoding="utf-8")
    subprocess.run([DEFAULT_JAVA / "javac.exe", "@" + str(args)], check=True, cwd=ROOT)
    with ZipFile(profile / "mods/erez-shelving-acceptance.jar", "w", compression=ZIP_DEFLATED) as archive:
        for file in classes.rglob("*.class"):
            archive.write(file, file.relative_to(classes).as_posix())
        archive.writestr("META-INF/neoforge.mods.toml", '''modLoader="javafml"
loaderVersion="[4,)"
license="Apache-2.0"
[[mods]]
modId="erez_shelving_acceptance"
version="1"
displayName="EREZCRAFT shelving acceptance"
''')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("work", type=Path)
    args = parser.parse_args()
    root = args.work.resolve(strict=True)
    assert root.is_relative_to((ROOT / ".verification").resolve())
    candidate = json.loads((root / "upstream.json").read_bytes())
    work = Path(tempfile.mkdtemp(prefix="dedicated-", dir=root))
    print(work, flush=True)
    profile = prepare(args.base.resolve(strict=True), work, [])
    mod_digests = {}
    for name, metadata in candidate.items():
        assert Path(name).name == name and sha(root / name) == metadata["sha256"]
        target = profile / "mods" / name
        assert not target.exists()
        shutil.copyfile(root / name, target)
        mod_digests[name] = sha(target)
    build_fixture(work, profile)
    vm_args = work / "vm-args.txt"
    vm_args.write_text("\n".join(line for line in (DEFAULT_RUNTIME / "vm-args.txt").read_text(encoding="utf-8").splitlines()
                                if not line.startswith("-Derezcraft.comfortDedicatedProbe=")) + "\n", encoding="utf-8")
    command = [str(DEFAULT_JAVA / "java.exe"), "-Xms512m", "-Xmx4G", "-XX:+UseG1GC", "-XX:ActiveProcessorCount=2",
               "@" + str(DEFAULT_RUNTIME / "classpath-args.txt"), "@" + str(vm_args), "@" + str(DEFAULT_RUNTIME / "program-args.txt")]
    environment = {key: value for key, value in os.environ.items()
                   if key.upper() not in {"MOD_CLASSES", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS"}}
    phases = {}
    for phase in ("warm", "cold"):
        with (work / f"server-{phase}.log").open("xb") as log:
            subprocess.run(command, cwd=profile, env=environment, stdin=subprocess.DEVNULL, stdout=log,
                           stderr=subprocess.STDOUT, timeout=290, check=True, creationflags=subprocess.CREATE_NO_WINDOW)
        receipt_file = profile / f"shelving-{phase}.json"
        if not receipt_file.is_file():
            raise RuntimeError(f"NeoForge did not run the {phase} fixture. See {work / f'server-{phase}.log'}")
        receipt = json.loads(receipt_file.read_bytes())
        if not receipt["passed"] or len(receipt["blocks"]) != 8:
            raise RuntimeError(str(receipt))
        phases[phase] = receipt
        print(f"{phase}: {len(receipt['blocks'])} storage menus passed", flush=True)
    proof = {"passed": True, "fixture": work.name, "mods": mod_digests, "phases": phases, "serverOnly": True}
    (root / "shelving-dedicated.json").write_text(json.dumps(proof, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
