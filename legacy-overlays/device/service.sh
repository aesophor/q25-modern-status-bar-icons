#!/system/bin/sh
# KernelSU-Next boot script (/data/adb/service.d/q25-custom-signal-bars.sh). Waits for boot, then re-applies overlays.
# Output goes through a pipe, never straight to a file: `cmd overlay` passes its stdout/stderr fds to
# system_server, and SELinux refuses fds of /data/adb files -> "Failed transaction" (seen on 2026-12-21).
until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 2; done
sleep 5
sh /data/adb/q25-custom-signal-bars/apply.sh 2>&1 </dev/null | cat > /data/adb/q25-custom-signal-bars/last.log
