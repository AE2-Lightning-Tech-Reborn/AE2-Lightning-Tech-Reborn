"""Run an independent Forge development client and loopback dedicated server in new QA directories."""

import argparse
import json
import os
from pathlib import Path
import re
import socket
import subprocess
import time


def wait_for_server(process, log, timeout):
    deadline = time.monotonic() + timeout
    while process.poll() is None and time.monotonic() < deadline:
        if "Done (" in log.read_text("utf-8", errors="replace"):
            return
        time.sleep(1)
    raise RuntimeError("Dedicated server failed to become ready within the startup budget")


def run(java_home, run_name):
    root = Path(__file__).resolve().parents[1]
    base = root / "build/client-dedicated" / run_name
    if base.exists():
        raise FileExistsError("Retain earlier results and use a fresh run name")
    base.mkdir(parents=True)
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    environment = os.environ.copy()
    environment["JAVA_HOME"] = str(java_home)
    environment["PATH"] = str(java_home / "bin") + os.pathsep + environment["PATH"]
    version = subprocess.run([str(java_home / "bin/java.exe"), "-version"], capture_output=True, text=True, check=True)
    if not re.search(r'version "17\.', version.stderr):
        raise ValueError("This client pair profile requires Java 17")
    command = [os.environ.get("COMSPEC", "cmd.exe"), "/d", "/c", "gradlew.bat",
               "-Dorg.gradle.jvmargs=-Xmx1G", "-I", "scripts/client-dedicated-test.init.gradle",
               f"-PclientPairPort={port}", f"-PclientPairRun={run_name}"]
    processes = {}
    logs = {}
    status = {"status": "FAIL", "profile": "development", "loopback": True}
    started = time.monotonic()
    try:
        for side, task in (("server", "runServer"), ("client", "runClient")):
            if side == "client":
                wait_for_server(processes["server"], base / "server.local.log", 600)
            logs[side] = (base / (side + ".local.log")).open("xb")
            processes[side] = subprocess.Popen(command + [task], cwd=root, env=environment,
                    stdin=subprocess.PIPE, stdout=logs[side], stderr=subprocess.STDOUT,
                    creationflags=subprocess.CREATE_NO_WINDOW)
            print(side + " started", flush=True)
        client_exit = processes["client"].wait(timeout=600)
        server = processes["server"]
        server.stdin.write(b"stop\n")
        server.stdin.flush()
        server_exit = server.wait(timeout=60)
        client_result = base / "client/client-dedicated-result.txt"
        server_result = base / "server/client-dedicated-server-result.txt"
        status.update(clientExit=client_exit, serverExit=server_exit,
                clientResult=client_result.read_text("utf-8") if client_result.is_file() else "missing",
                serverResult=server_result.read_text("utf-8") if server_result.is_file() else "missing")
        if (client_exit == server_exit == 0 and status["clientResult"].startswith("PASS:")
                and status["serverResult"].startswith("PASS: joins=2;")):
            status["status"] = "PASS"
    except Exception as failure:
        status["error"] = str(failure)
    finally:
        for side, process in processes.items():
            if process.poll() is None:
                if side == "server":
                    try:
                        process.stdin.write(b"stop\n")
                        process.stdin.flush()
                        process.wait(timeout=30)
                    except (OSError, subprocess.TimeoutExpired):
                        pass
                if process.poll() is None:
                    subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"], capture_output=True, check=False)
                    process.wait(timeout=15)
            logs[side].close()
        status["elapsedSeconds"] = round(time.monotonic() - started, 3)
        (base / "result.json").write_text(json.dumps(status, ensure_ascii=False, indent=2) + "\n", "utf-8")
    print(json.dumps(status, ensure_ascii=False), flush=True)
    return 0 if status["status"] == "PASS" else 1


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", type=Path, required=True)
    parser.add_argument("--run-name", default=time.strftime("run-%Y%m%d-%H%M%S"))
    options = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_-]+", options.run_name):
        parser.error("Use an isolated run name consisting of letters, numbers, hyphens or underscores")
    raise SystemExit(run(options.java_home, options.run_name))
