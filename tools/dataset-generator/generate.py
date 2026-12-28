#!/usr/bin/env python3
"""Generates the application's datasets from Factorio's own prototype definitions.

usage: generate.py --prototypes DIR --labels DIR --output DIR [--only DATASET_ID]

  --prototypes  directory with one checkout of wube/factorio-data per tag, named by tag (e.g. 2.1.28)
  --labels      checkout of factoriolab/factoriolab (English names and icon sprite sheets only)
"""
from __future__ import annotations

import argparse
import json
import re
import shutil
from pathlib import Path

from data_stage import DataStage
from extractor import DatasetExtractor

HERE = Path(__file__).parent


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--prototypes", type=Path, required=True)
    parser.add_argument("--labels", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--only")
    args = parser.parse_args()

    for path in sorted((HERE / "definitions").glob("*.json")):
        definition = json.loads(path.read_text("utf-8"))
        if args.only and args.only != definition["id"]:
            continue
        stage = DataStage(args.prototypes / definition["tag"], definition["mods"], definition["featureFlags"])
        label_dir = args.labels / "public" / "data" / definition["iconSet"]
        labels = json.loads((label_dir / "data.json").read_text("utf-8"))
        dataset = DatasetExtractor(definition, stage.run(), stage.versions, labels, stage.names("technology-name")).extract()

        target = args.output / definition["id"]
        target.mkdir(parents=True, exist_ok=True)
        text = json.dumps(dataset, ensure_ascii=False, indent=1)
        # One recipe or item per line keeps diffs between game versions readable.
        text = re.sub(r"\n {3,}", " ", text)
        text = re.sub(r"\n {2}(?=[}\]])", " ", text)
        (target / "dataset.json").write_text(text + "\n", "utf-8")
        shutil.copyfile(label_dir / "icons.webp", target / "icons.webp")
        print(definition["id"], {k: len(v) for k, v in dataset.items() if isinstance(v, list)})


if __name__ == "__main__":
    main()
