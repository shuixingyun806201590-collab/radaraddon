"""Keep WSL software rendering off the player's Windows host during play."""
import os
from pathlib import Path
import shutil
import subprocess
import time


class PlayerBusy(OSError):
    """Transient refusal, including a Windows probe that could not confirm idle."""


# Evaluate on Windows. Do not send process details or launch tokens to the pool.
PROBE = r"""
$ErrorActionPreference = 'Stop'
$java = Get-CimInstance Win32_Process -Filter "Name='javaw.exe' OR Name='java.exe'" -Property ProcessId,CommandLine
foreach ($p in $java) {
    if ($p.CommandLine -match '\bforgeclient(?:userdev|dev)?\b|net\.minecraft\.client\.main\.Main\b|(?:--gameDir|\.minecraft[\\/]versions[\\/]).*海猴') {
        'BUSY'
        exit 0
    }
    if ((Get-Process -Id $p.ProcessId -ErrorAction SilentlyContinue).MainWindowTitle -match 'Minecraft|海猴') {
        'BUSY'
        exit 0
    }
}
'IDLE'
"""


def windows_busy():
    exe = shutil.which("powershell.exe") or "/mnt/c/Windows/System32/WindowsPowerShell/v1.0/powershell.exe"
    try:
        result = subprocess.run([exe, "-NoLogo", "-NoProfile", "-NonInteractive", "-WindowStyle",
                                 "Hidden", "-Command", PROBE], stdin=subprocess.DEVNULL,
                                capture_output=True, check=True, timeout=6)
    except (OSError, subprocess.SubprocessError) as error:
        raise PlayerBusy("TK017_PROBE_FAILED: check WSL Windows interop before retrying") from error
    answer = result.stdout.strip()
    if answer not in (b"IDLE", b"BUSY"):
        raise PlayerBusy("TK017_PROBE_FAILED: Windows client status unknown")
    return answer == b"BUSY"


class PlayerGuard:
    def __init__(self, mock_root=None):
        self.mock_root = mock_root
        self.wsl = "microsoft" in os.uname().release.lower() or "WSL_DISTRO_NAME" in os.environ
        self.next_check = 0.0

    def check(self, *, force=False):
        if not force and time.monotonic() < self.next_check:
            return
        if self.mock_root is not None:
            busy = (Path(self.mock_root) / "player.online").exists()
        else:
            busy = self.wsl and windows_busy()
        if busy:
            raise PlayerBusy("TK017_PLAYER_ACTIVE: retry after the Windows Minecraft client exits")
        self.next_check = time.monotonic() + (0.05 if self.mock_root is not None else 6.0)
