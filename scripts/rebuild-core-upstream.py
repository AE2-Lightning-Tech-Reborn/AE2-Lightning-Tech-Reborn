import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess


def run(arguments, directory):
    subprocess.run(arguments, cwd=directory, check=True)


def apply_patch(directory, path):
    contents = path.read_text(encoding="utf-8").replace("\r\n", "\n")
    subprocess.run(
        ["git", "apply", "--whitespace=nowarn", "-"],
        cwd=directory,
        input=contents.encode("utf-8"),
        check=True,
    )


def main():
    root = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser()
    parser.add_argument("--directory", type=Path, default=root / "build/core-upstream-20261213-rebuild")
    arguments = parser.parse_args()
    directory = arguments.directory.resolve()
    delivery = root / "diagnostics/core-upstream-20261213"
    manifest = json.loads((delivery / "manifest.json").read_text(encoding="utf-8"))
    base_patch = root / manifest["baselinePatch"]["path"]
    increment = delivery / "core-increment.patch"
    for path, expected in [(base_patch, manifest["baselinePatch"]["sha256"]),
                           (increment, manifest["incrementSha256"])]:
        actual = hashlib.sha256(path.read_bytes().replace(b"\r\n", b"\n")).hexdigest()
        if actual != expected:
            raise ValueError(f"Patch hash mismatch for {path.name}")
    if not directory.exists():
        directory.parent.mkdir(parents=True, exist_ok=True)
        run(["git", "clone", "--no-checkout", manifest["repository"], str(directory)], root)
        run(["git", "fetch", "origin", manifest["baseCommit"]], directory)
        run(["git", "checkout", "--detach", manifest["baseCommit"]], directory)
        apply_patch(directory, base_patch)
        apply_patch(directory, increment)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=directory, text=True).strip()
    if head != manifest["baseCommit"]:
        raise ValueError(f"Core base mismatch in {directory}")
    for relative in manifest["removedPaths"]:
        if (directory / relative).exists():
            raise ValueError(f"Excluded Core input still exists: {relative}")
    for relative, expected in manifest["sourceHashes"].items():
        path = directory / relative
        contents = path.read_bytes()
        if path.suffix in manifest["sourceTextExtensions"]:
            contents = contents.replace(b"\r\n", b"\n")
        if hashlib.sha256(contents).hexdigest() != expected:
            raise ValueError(f"Core source mismatch for {relative}")
    wrapper = str(directory / ("gradlew.bat" if os.name == "nt" else "gradlew"))
    run([wrapper, "test", "build", "generatePomFileForMavenJavaPublication", "--no-daemon"], directory)
    artifact = directory / "build/libs/thunderbolt-forge-1.20.1-2.0.4.jar"
    print(f"Release SHA-256 {hashlib.sha256(artifact.read_bytes()).hexdigest()}")
    print(artifact)


if __name__ == "__main__":
    main()
