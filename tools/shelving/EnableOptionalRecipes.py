"""Guard Aesthetic Shelving's modded-wood recipes with NeoForge conditions."""

import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile


UPSTREAM_SHA256 = "d06a48c36981e0e948c217847fb76fcb7dc25ec641c329d129937b489ba3a488"
OPTIONAL_WOODS = {"arborealnature", "missingtrees", "natures_spirit", "silverwoodtrees", "whisperleaftrees", "wildfields"}
RECIPES = "data/aestheticshelving/recipe/"


def conditions(value):
    if isinstance(value, list):
        return set().union(*(conditions(item) for item in value))
    if isinstance(value, dict):
        if "item" in value:
            return {value["item"].split(":", 1)[0]} - {"minecraft", "aestheticshelving"}
        return set().union(*(conditions(item) for item in value.values()))
    return set()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("upstream", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    assert hashlib.sha256(args.upstream.read_bytes()).hexdigest() == UPSTREAM_SHA256
    changed = Counter()
    with ZipFile(args.upstream) as upstream, ZipFile(args.destination, "x") as output:
        for entry in upstream.infolist():
            payload = upstream.read(entry)
            if entry.filename.startswith(RECIPES) and entry.filename.endswith(".json"):
                recipe = json.loads(payload)
                required = conditions(recipe["key"])
                assert required <= OPTIONAL_WOODS and "neoforge:conditions" not in recipe
                if required:
                    recipe["neoforge:conditions"] = [
                        {"type": "neoforge:mod_loaded", "modid": mod} for mod in sorted(required)
                    ]
                    payload = (json.dumps(recipe, indent=2) + "\n").encode("utf-8")
                    changed.update(required)
            output.writestr(entry, payload)
    assert set(changed) == OPTIONAL_WOODS and sum(changed.values()) == 336
    with ZipFile(args.upstream) as upstream, ZipFile(args.destination) as output:
        assert output.namelist() == upstream.namelist()
        differences = [name for name in output.namelist() if output.read(name) != upstream.read(name)]
        assert len(differences) == 336 and all(name.startswith(RECIPES) for name in differences)
    print(json.dumps({"conditionalRecipes": len(differences), "recipesByMod": changed}, indent=2))


if __name__ == "__main__":
    main()
