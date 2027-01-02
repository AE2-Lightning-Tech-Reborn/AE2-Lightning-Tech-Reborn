"""Run the wireless FE all-paths GameTest benchmark suite in a single JVM and recycle temp world."""
import argparse
import ctypes
import csv
import json
import os
from pathlib import Path
import subprocess
import sys
import time


def recycle(directory: Path, root: Path) -> bool:
    directory = directory.resolve()
    if root.resolve() not in directory.parents or directory == root.resolve():
        raise ValueError(f"Refusing cleanup outside benchmark root: {directory}")
    if os.name != "nt":
        return False

    class SHFILEOPSTRUCT(ctypes.Structure):
        _fields_ = [
            ("hwnd", ctypes.c_void_p),
            ("wFunc", ctypes.c_uint),
            ("pFrom", ctypes.c_wchar_p),
            ("pTo", ctypes.c_wchar_p),
            ("fFlags", ctypes.c_ushort),
            ("fAnyOperationsAborted", ctypes.c_int),
            ("hNameMappings", ctypes.c_void_p),
            ("lpszProgressTitle", ctypes.c_wchar_p),
        ]

    op = SHFILEOPSTRUCT()
    op.wFunc = 3  # FO_DELETE
    op.pFrom = str(directory) + "\0\0"
    op.fFlags = 0x40 | 0x10 | 0x4 | 0x400
    res = ctypes.windll.shell32.SHFileOperationW(ctypes.byref(op))
    return res == 0 and not op.fAnyOperationsAborted and not directory.exists()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--scenarios", default="all", help="Comma-separated scenario names or 'all'")
    parser.add_argument("--warmup", type=int, default=120)
    parser.add_argument("--samples", type=int, default=300)
    parser.add_argument("--label", default=time.strftime("%Y%m%d-%H%M%S"))
    parser.add_argument("--no-daemon", action="store_true")
    parser.add_argument("--keep-worlds", action="store_true")
    parser.add_argument("--thunderbolt-jar", type=Path, help="Use a local Thunderbolt JAR for this Minecraft version")
    args = parser.parse_args()

    repo = Path(__file__).resolve().parents[1]
    output = repo / "build" / "reports" / "fe-all-bench" / args.label
    output.mkdir(parents=True, exist_ok=True)
    report = output / "suite.json"
    world_dir = output / "world"
    gradlew = str(repo / ("gradlew.bat" if os.name == "nt" else "gradlew"))

    cmd = [
        gradlew,
        "-I", "scripts/wireless-energy-test.init.gradle",
        "-I", "scripts/wireless-fe-all-paths-benchmark.init.gradle",
        f"-PwirelessEnergyGameTestDirectory={world_dir.relative_to(repo / 'build').as_posix()}",
        f"-PallFeScenario={args.scenarios}",
        f"-PallFeWarmup={args.warmup}",
        f"-PallFeSamples={args.samples}",
        f"-PallFeReport={report}",
        "runGameTestServer",
        "--offline",
        "--no-configuration-cache",
    ]
    if args.no_daemon:
        cmd.append("--no-daemon")
    if args.thunderbolt_jar:
        cmd.append(f"-Pthunderbolt_local_jar={args.thunderbolt_jar.resolve()}")

    print(f"Running all-paths suite ({args.scenarios}) -> {output}", flush=True)
    log_path = output / "suite.log"
    with log_path.open("w", encoding="utf-8") as log:
        proc = subprocess.run(cmd, cwd=repo, stdout=log, stderr=subprocess.STDOUT, timeout=900)
    if proc.returncode != 0 or not report.exists():
        print(f"FAILED (exit={proc.returncode}), see {log_path}", file=sys.stderr)
        return 1

    raw = json.loads(report.read_text(encoding="utf-8"))
    raw.sort(key=lambda item: item["scenario"])
    rows = []
    for data in raw:
        row = {
            "scenario": data["scenario"],
            "meanMs": round(data["tickMs"]["mean"], 4),
            "p95Ms": round(data["tickMs"]["p95"], 4),
            "p99Ms": round(data["tickMs"]["p99"], 4),
            "postMeanMs": round(data["postTickMs"]["mean"], 4),
            "allocKB": round(data["meanTickAllocatedBytes"] / 1024.0, 2),
            "fePerTick": round(data["sampleDeliveredFePerTick"], 1),
            "simsPerTick": round(data["sampleSimulationsPerTick"], 2),
            "recvsPerTick": round(data["sampleReceiveCallsPerTick"], 2),
            "meSim": data["meSimulateExtractsTotal"],
            "meExt": data["meModulateExtractsTotal"],
            "meIns": data["meModulateInsertsTotal"],
            "gcMs": data["gcMillis"],
            "wake30Fe": data.get("wakeFirst30TicksDeliveredFe", ""),
        }
        rows.append(row)

    (output / "summary.json").write_text(json.dumps(rows, indent=2), encoding="utf-8")
    with (output / "summary.csv").open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)

    print("| Scenario | Mean(ms) | P95(ms) | P99(ms) | Post(ms) | Alloc(KB/t) | FE/t | Sims/t | Recv/t | ME(sim/ext/ins) | Wake30 |")
    print("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- | ---: |")
    for r in rows:
        print(
            f"| {r['scenario']} | {r['meanMs']:.4f} | {r['p95Ms']:.4f} | {r['p99Ms']:.4f} | "
            f"{r['postMeanMs']:.4f} | {r['allocKB']:.2f} | {r['fePerTick']:.0f} | "
            f"{r['simsPerTick']:.2f} | {r['recvsPerTick']:.2f} | "
            f"{r['meSim']}/{r['meExt']}/{r['meIns']} | {r['wake30Fe']} |"
        )

    if not args.keep_worlds and world_dir.exists():
        recycle(world_dir, output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
