# Frees the ports this application uses (8082 web, 6565 gRPC) when an OLD copy of
# it is still running in the background - the cause of the error
#     "Web server failed to start. Port 8082 was already in use."
#
# Run from the project folder:
#     powershell -ExecutionPolicy Bypass -File scripts\free-ports.ps1
#
# Only Java processes are stopped (the old copy of this app is one). Anything
# else using the port is reported but left alone.

$ports = 8082, 6565
$found = $false
foreach ($port in $ports) {
    $connections = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    foreach ($conn in $connections) {
        $found = $true
        $proc = Get-Process -Id $conn.OwningProcess -ErrorAction SilentlyContinue
        $name = if ($proc) { $proc.ProcessName } else { "unknown" }
        Write-Host "Port $port is used by process '$name' (PID $($conn.OwningProcess))."
        if ($name -in @("java", "javaw")) {
            Stop-Process -Id $conn.OwningProcess -Force
            Write-Host "  -> stopped (a Java process: most likely the old copy of this application)."
        } else {
            Write-Host "  -> NOT stopped: it is not a Java process. Close that program yourself, or run this app on another port (see README)."
        }
    }
}
if (-not $found) { Write-Host "Ports 8082 and 6565 are free." }
