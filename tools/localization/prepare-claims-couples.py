"""Build the alpha48 client with the two localization mixins and prepare a disposable GUI test."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[2]
STAGE = ROOT / ".verification/localization49"
BASE = ROOT / ".verification/shader-startup-r1/client48"
CLIENT = STAGE / "client49"
PROFILE = ROOT / ".verification/ntm-native-localization49"
UI = "mods/erezcraft-client-ui-0.5.0.jar"
MARKER = "config/erezcraft-pack.json"
PACK = ROOT / "distribution/resourcepacks/erezcraft-ru"
DOWNLOADS = ROOT / ".verification/social-economy-r1/downloads"


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def compile_files(name, sources, classpath):
    classes = STAGE / name
    classes.mkdir(exist_ok=True)
    args = STAGE / f"{name}.args"
    empty = STAGE / "empty-sourcepath"
    empty.mkdir(exist_ok=True)
    args.write_text(
        f'-proc:none\n-implicit:none\n-encoding UTF-8\n-sourcepath "{empty.as_posix()}"\n'
        f'-cp "{classpath}"\n-d "{classes.as_posix()}"\n'
        + "".join(f'"{source.as_posix()}"\n' for source in sources),
        encoding="utf-8",
    )
    javac = ROOT / ".verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe"
    subprocess.run([str(javac), "@" + str(args)], check=True)
    return classes


def copy_candidate_files(source, destination, files, copy_always=()):
    destination.mkdir(exist_ok=True)
    for relative, expected in files.items():
        src = source / relative
        assert digest(src) == expected, relative
        dst = destination / relative
        dst.parent.mkdir(parents=True, exist_ok=True)
        if dst.exists():
            assert digest(dst) == expected, relative
        elif relative in copy_always or src.suffix not in {".jar", ".zip"}:
            shutil.copyfile(src, dst)
        else:
            os.link(src, dst)


def main():
    STAGE.mkdir(exist_ok=True)
    base = load(BASE.parent / "release48-candidate.json")
    sources = ROOT / "src/clientUi/java/pro/erez/clientui/mixin"
    mixins = ("CouplesJournalMixin", "CouplesRelationshipMixin")
    classpath = (ROOT / ".verification/create-expansion-r1/compile-classpath.txt").read_text().strip()
    classes = compile_files("ui-classes", [sources / f"{name}.java" for name in mixins], classpath)
    with zipfile.ZipFile(BASE / UI) as archive:
        original = {name: archive.read(name) for name in archive.namelist()}
    entries = dict(original)
    config = json.loads(entries["erezcraft-ui.mixins.json"])
    for name in mixins:
        entry = f"pro/erez/clientui/mixin/{name}.class"
        entries[entry] = (classes / entry).read_bytes()
        config["client"].append(name)
    entries["erezcraft-ui.mixins.json"] = json.dumps(config, indent=2).encode()
    for locale in ("ru_ru", "en_us"):
        entry = f"assets/erezcraft_ui/lang/{locale}.json"
        current = json.loads(entries[entry])
        source = load(ROOT / "src/clientUi/resources" / entry)
        current.update((k, v) for k, v in source.items() if k.startswith("gui.erezcraft_ui.couples"))
        entries[entry] = json.dumps(current, ensure_ascii=False, indent=2).encode()
    for name in (
        "assets/openpartiesandclaims/lang/ru_ru.json",
        "assets/couplesmod/lang/ru_ru.json",
        "LICENSE-RTC-OPAC.txt",
    ):
        entries[name] = (PACK / name).read_bytes()
    copy_candidate_files(BASE, CLIENT, {k: h for k, h in base["files"].items() if k not in {UI, MARKER}})
    with zipfile.ZipFile(CLIENT / UI, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in sorted(entries.items()):
            archive.writestr(name, data)
    marker = load(BASE / MARKER)
    marker.update(packVersion="0.1.0-alpha.49", deliveryRelease=49)
    write(CLIENT / MARKER, marker)
    files = {p.relative_to(CLIENT).as_posix(): digest(p) for p in CLIENT.rglob("*") if p.is_file()}
    assert files.keys() == base["files"].keys()
    assert {k for k in files if files[k] != base["files"][k]} == {UI, MARKER}
    write(STAGE / "release49-candidate.json", {"root": str(CLIENT), "files": files})

    if PROFILE.exists():
        assert not (PROFILE / "saves").exists(), "Use a fresh isolated profile"
        shutil.copyfile(CLIENT / UI, PROFILE / UI)
        shutil.copyfile(CLIENT / MARKER, PROFILE / MARKER)
        shutil.copyfile(CLIENT / "config/iris.properties", PROFILE / "config/iris.properties")
    copy_candidate_files(CLIENT, PROFILE, files, copy_always=(UI,))
    sys.path.insert(0, str(ROOT / "tools"))
    from verification_settings import seed_options
    owner = Path(load(ROOT / ".verification/settings-audio-r1/owner-path.json")["instance"])
    overrides = {
        "lang": "ru_ru", "resourcePacks": '["vanilla","mod_resources"]',
        "incompatibleResourcePacks": "[]", "renderDistance": 6, "simulationDistance": 5,
        "guiScale": 2, "maxFps": 90, "enableVsync": "false", "fullscreen": "false",
    }
    if not (PROFILE / "options.txt").exists():
        write(PROFILE / "inherited-settings.json", seed_options(owner, PROFILE, overrides))
    (PROFILE / "config/iris.properties").write_text("enableShaders=false\n")
    libraries = [
        DOWNLOADS / "couplesmod-1.0.3.jar",
        DOWNLOADS / "open-parties-and-claims-neoforge-1.21.1-0.33.0.jar",
    ]
    probe = compile_files("probe-classes", [ROOT / "tools/localization/ClaimsCouplesCheck.java"],
                          classpath + ";" + ";".join(p.as_posix() for p in libraries))
    with zipfile.ZipFile(PROFILE / "mods/erez-locale-probe.jar", "w", zipfile.ZIP_DEFLATED) as archive:
        for path in probe.rglob("*.class"):
            archive.write(path, path.relative_to(probe).as_posix())
        archive.writestr("META-INF/neoforge.mods.toml", '''modLoader="javafml"
loaderVersion="[4,)"
license="Apache-2.0"
[[mods]]
modId="erez_locale_probe"
version="1"
displayName="Disposable localization verification"
''')
    shutil.copyfile(ROOT / ".verification/ntm-native-r21/base-manifest.json", PROFILE / "base-manifest.json")
    write(PROFILE / "ntm-fixture.json", {"candidate_sha256": files[UI]})
    (PROFILE / ".ntm-network-address").write_text("Runner marker only. No public server connection.\n")
    print(json.dumps({"files": len(files), "changed": [UI, MARKER], "profile": str(PROFILE)}))


if __name__ == "__main__":
    main()
