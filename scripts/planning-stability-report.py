"""Package step-1 behavior evidence, without machine classpaths or environment logs."""
import hashlib
import json
import re
from pathlib import Path
import shutil
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / "build/planning-stability-step1"
OUT = ROOT / "diagnostics/planning-stability-step1"
OUT.mkdir(parents=True, exist_ok=True)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def write(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


spec = read(ROOT / "src/planningTest/resources/planning-stability-step1/scenarios.json")
expected = 2 * sum(len(spec[axis][field]) for axis, field in [
    ("quantity", "amounts"), ("depth", "depths"), ("width", "widths"), ("adversarial", "widths")])
rows = []
raw_dir = OUT / "raw"
raw_dir.mkdir(exist_ok=True)
for path in sorted((BUILD / "evidence").glob("matrix-*.json")):
    row = read(path)
    row["rawObservationSha256"] = digest(path)
    row["source"] = path.relative_to(ROOT).as_posix()
    delta = row.pop("programDelta", {})
    row["targetDelta"] = delta.get("step1:node/0" if row["scenario"]["shape"] == "chain" else "step1:target")
    for field in ("rawFailure", "adapterFailure"):
        if field in row:
            row[field + "Head"] = row.pop(field).splitlines()[:8]
            shutil.copyfile(path, raw_dir / path.name)
            if not row.get("previewFutureReturned", False):
                row["previewCallMs"] = None
    rows.append(row)
assert len(rows) == expected, (len(rows), expected)

suites = []
for path in sorted((BUILD / "test-results/test").glob("TEST-*.xml")):
    suite = ET.parse(path).getroot()
    suites.append({"suite": suite.attrib["name"], **{
        field: int(suite.attrib[field]) for field in ("tests", "failures", "errors", "skipped")},
        "xmlSha256": digest(path)})
totals = {field: sum(suite[field] for suite in suites) for field in ("tests", "failures", "errors", "skipped")}
totals["passed"] = totals["tests"] - totals["failures"] - totals["errors"] - totals["skipped"]

summary = {
    "scope": "Step 1 baseline diagnostic evidence; not a fix or reproduction of the unknown user incident",
    "ae2ltHead": "6a7683bcf38841d53a9559cc2cf0f0551706340d",
    "coreHead": "6fd69676aa815c6873b76d8b6a486dfaef7da1db",
    "inputSha256": digest(ROOT / "src/planningTest/resources/planning-stability-step1/scenarios.json"),
    "environment": read(BUILD / "evidence/environment.json"),
    "matrix": rows,
    "junit": {"totals": totals, "suites": suites},
    "failureControls": read(BUILD / "evidence/failure-controls.json"),
    "cancelControl": read(BUILD / "evidence/cancel-control.json"),
    "missingControl": read(BUILD / "evidence/missing-control.json"),
    "limitations": [
        "Proxy grid and exact storage; distinct synthetic primary keys; no fuzzy substitution or cycles",
        "Explicit exact backend invocation, including small quantities; does not prove native long gateway behavior",
        "Two passes in one JVM; other tests may prewarm the planner; no isolated cold-start performance claim",
        "Adversarial 8192-slot single pattern exceeds this repo's 18-input encoding UI",
        "No claim that raw StackOverflowError reaches a particular live client screen",
        "Actual menu cancellation, stale callbacks, full GTLCore pack and confirmation/submission are not covered by JUnit",
    ],
}
game_log = ROOT / "build/planning-stability-step1-gametest-isolated.log"
if game_log.exists():
    game_text = game_log.read_text(encoding="utf-8", errors="replace")
    game_lines = [line for line in game_text.splitlines() if any(marker in line for marker in (
        "Enabled Gametest Namespaces:", " tests are now running!", "required tests passed"))]
    assert re.search(r"All 5 required tests passed", game_text), "GameTest evidence is incomplete"
    summary["gametest"] = {
        "passed": 5, "expected": 5, "sourceLogSha256": digest(game_log), "evidence": game_lines,
        "scope": "Mapped Forge dedicated server, five existing planning/readiness tests; no full GTLCore pack or GUI",
        "sourceSha256": digest(ROOT / "src/jdb/java/com/moakiee/ae2lt/debug/planning/PlanningOptimizationGameTests.java"),
        "stagedSourceSha256": digest(BUILD / "game-fixture-src/com/moakiee/ae2lt/debug/planning/PlanningOptimizationGameTests.java"),
        "templateSha256": digest(ROOT / "src/jdb/resources/data/ae2lt_machine_recharge/structures/empty.nbt"),
        "priorZeroTestAttempt": "Guard rejected All 0 required tests passed; template namespace filter was corrected in staged fixture only",
    }
write(OUT / "results.json", summary)
shutil.copyfile(BUILD / "evidence/dependencies.json", OUT / "dependencies.json")

artifacts = []
for path in sorted((BUILD / "libs").glob("*.jar")):
    artifacts.append({"path": path.relative_to(ROOT).as_posix(), "bytes": path.stat().st_size,
                      "sha256": digest(path), "role": "fresh isolated baseline build; no production source changes"})
for path in sorted((BUILD / "inputs/core-gtl-unfixed-6fd69676/maven").rglob("*")):
    if path.suffix in (".jar", ".pom"):
        artifacts.append({"path": path.relative_to(ROOT).as_posix(), "bytes": path.stat().st_size,
                          "sha256": digest(path), "role": "fixed Core member input"})
write(OUT / "artifacts.json", artifacts)
manifest = [{"path": path.relative_to(ROOT).as_posix(), "sha256": digest(path)}
            for path in sorted(OUT.rglob("*")) if path.is_file() and path.name != "manifest.json"]
write(OUT / "manifest.json", manifest)
print(json.dumps({"matrixCases": len(rows), "junit": totals, "artifacts": len(artifacts)}))
