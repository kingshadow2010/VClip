"""Run offline Studio checks in an isolated Windows job. Start in the repo root.

Use check for a read-only capacity check. No existing processes are attached.
The test or client may be interrupted abruptly, so only use the benchmark instance.
"""
import argparse
import ctypes as c
from ctypes import wintypes as w
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time

if sys.platform != "win32":
    sys.exit("This runner requires Windows. Use the Gradle tasks directly on other systems.")

api = c.WinDLL("kernel32", use_last_error=True)
api.CreateJobObjectW.restype = w.HANDLE
api.AssignProcessToJobObject.argtypes = [w.HANDLE, w.HANDLE]
api.TerminateJobObject.argtypes = [w.HANDLE, w.UINT]
api.CloseHandle.argtypes = [w.HANDLE]
api.SetInformationJobObject.argtypes = [w.HANDLE, c.c_int, c.c_void_p, w.DWORD]
JOB_OBJECT_EXTENDED_LIMIT_INFORMATION = 9
KILL_ON_JOB_CLOSE = 0x2000


class Limits(c.Structure):
    # JOBOBJECT_BASIC_LIMIT_INFORMATION followed by IO_COUNTERS and four
    # SIZE_T fields. Keep the platform-dependent alignment of both records.
    class Basic(c.Structure):
        _fields_ = [
            ("process_time", c.c_int64), ("job_time", c.c_int64), ("flags", w.DWORD),
            ("min_set", c.c_size_t), ("max_set", c.c_size_t), ("processes", w.DWORD),
            ("affinity", c.c_size_t), ("priority", w.DWORD), ("scheduling", w.DWORD),
        ]

    _fields_ = [("basic", Basic), ("io", c.c_uint64 * 6), ("memory", c.c_size_t * 4)]


class Memory(c.Structure):
    # MEMORYSTATUSEX. The page-file values describe commit capacity.
    _fields_ = [("length", w.DWORD), ("load", w.DWORD)] + [
        (key, c.c_uint64) for key in "ram free total available address space other".split()
    ]


def memory():
    status = Memory()
    status.length = c.sizeof(status)
    if not api.GlobalMemoryStatusEx(c.byref(status)):
        raise c.WinError(c.get_last_error())
    return status.available >> 20, status.free >> 20


def run(args, log, env):
    # Wait for assignment before Gradle can create any descendants. Do not
    # target other java.exe processes or reuse an existing Gradle daemon.
    gate = ('import sys, subprocess; sys.exit(subprocess.run(sys.argv[1:],'
            'stdin=subprocess.DEVNULL).returncode if input()=="ok" else 99)')
    job = api.CreateJobObjectW(None, None)
    if not job:
        raise c.WinError(c.get_last_error())
    try:
        # An interrupted launcher must not leave an unattended game or build
        # running without its memory monitor. Only the parent owns this handle.
        limits = Limits()
        limits.basic.flags = KILL_ON_JOB_CLOSE
        if not api.SetInformationJobObject(job, JOB_OBJECT_EXTENDED_LIMIT_INFORMATION,
                                           c.byref(limits), c.sizeof(limits)):
            raise c.WinError(c.get_last_error())
        with subprocess.Popen([sys.executable, "-c", gate, *args], stdin=subprocess.PIPE,
                              stdout=log, stderr=subprocess.STDOUT, env=env) as child:
            if not api.AssignProcessToJobObject(job, int(child._handle)):
                error = c.WinError(c.get_last_error())
                child.terminate()
                raise error
            try:
                child.stdin.write(b"ok\n")
                child.stdin.close()
                low_since = None
                min_commit, min_ram = memory()
                while child.poll() is None:
                    commit, ram = memory()
                    min_commit, min_ram = min(min_commit, commit), min(min_ram, ram)
                    if ram >= 160:
                        low_since = None
                    elif low_since is None:
                        low_since = time.monotonic()
                    if commit < 3072 or (low_since is not None and time.monotonic() - low_since >= 15):
                        print("Stopping benchmark due to memory pressure (MiB)", commit, ram, flush=True)
                        return 98
                    time.sleep(.5)
                print("Minimum available commit / physical MiB", min_commit, min_ram)
                return child.returncode
            finally:
                if child.poll() is None and not api.TerminateJobObject(job, 98):
                    raise c.WinError(c.get_last_error())
    finally:
        api.CloseHandle(job)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["check", "build", "capture", "full"])
    parser.add_argument("--log", type=Path)
    options = parser.parse_args()
    commit, ram = memory()
    space = shutil.disk_usage(".").free >> 30
    print("Available commit / physical MiB", commit, ram, "disk GiB", space, flush=True)
    if options.mode == "check":
        return 0
    if commit < 6000 or ram < 1500 or space < 4:
        sys.exit("Insufficient headroom for a benchmark")
    if not options.log or options.log.suffix.lower() != ".log":
        parser.error("Specify a new --log NAME.log")
    if not Path("gradlew.bat").is_file():
        parser.error("Run from the VClip repository root")
    env = dict(os.environ)
    env.pop("VCLIP_TEST_DISPLAY", None)
    args = [str(Path("gradlew.bat").resolve()), "--offline",
            "-Dorg.gradle.jvmargs=-Xmx512m -XX:+UseSerialGC -Dfile.encoding=UTF-8",
            "--no-daemon", "--console=plain", "--max-workers=1", "-PpackagedTrial"]
    if options.mode == "build":
        args.extend(["build", "mapTrialDriver"])
    else:
        args.append("verifyPackagedClient")
        if options.mode == "capture":
            args.append("-PcapturePass")
    with options.log.open("xb") as log:
        return run(args, log, env)


if __name__ == "__main__":
    sys.exit(main())
