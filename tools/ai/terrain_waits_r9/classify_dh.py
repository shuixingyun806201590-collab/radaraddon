"""Classify R8 JFR allocation stacks from the empty-handler branch of DH 2.4.5."""
import argparse
from collections import Counter
import gzip
import json
from pathlib import Path


def classify(path):
    totals = Counter()
    selected = Counter()
    opener = gzip.open if path.suffix == ".gz" else open
    with opener(path, "rt", encoding="utf-8-sig") as stream:
        for row in stream:
            if ".LodDataBuilder.createFromChunk(" not in row or ".ApiEventInjector.fireAllEvents(" not in row:
                continue
            weight, count, truncated, rest = row.split("\t", 3)
            thread, cls, stack = rest.rstrip().split(" | ", 2)
            frames = stack.split(" <- ")
            lookup = [frame for frame in frames if ".DependencyInjector.getInternalLogic(" in frame]
            if len(lookup) != 1 or not any(".DependencyInjector.getAll(" in frame for frame in frames):
                continue
            site = lookup[0].rsplit(":", 1)[-1]
            if (cls, site) not in {("java.util.ArrayList", "228"), ("[Ljava.lang.Object;", "229")}:
                continue
            label = f"{cls} at getInternalLogic:{site}"
            for key, value in (("weightBytes",weight),("sampleEvents",count),("truncatedSampleEvents",truncated)):
                totals[label,key] += int(value)
            selected[label] += 1
    return {label:{key:totals[label,key] for key in ("weightBytes","sampleEvents","truncatedSampleEvents")} for label in sorted(selected)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stacks", type=Path)
    print(json.dumps(classify(parser.parse_args().stacks), indent=2))
