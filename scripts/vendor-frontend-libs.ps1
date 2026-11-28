# Self-host the three frontend libraries so the app no longer loads ANY script
# from a third-party CDN (OWASP Top 10:2025 A03 - Software Supply Chain Failures).
#
# Run ONCE from the project root, with internet access:
#     powershell -ExecutionPolicy Bypass -File scripts\vendor-frontend-libs.ps1
#
# What it does:
#   1. Downloads Chart.js, SockJS and STOMP into src\main\resources\static\js\vendor\
#   2. Prints each file's SHA-384 (SRI) hash for your report
#   3. Rewrites index.html to load the local copies instead of the CDN
#   4. Removes https://cdn.jsdelivr.net from the CSP in SecurityConfig.java
# Afterwards rebuild/restart the app.

$ErrorActionPreference = "Stop"
$root   = Split-Path -Parent $PSScriptRoot
$vendor = Join-Path $root "src\main\resources\static\js\vendor"
New-Item -ItemType Directory -Force -Path $vendor | Out-Null

$libs = @(
  @{ Url = "https://cdn.jsdelivr.net/npm/chart.js@4.4.4/dist/chart.umd.min.js";            File = "chart.umd.min.js"   },
  @{ Url = "https://cdn.jsdelivr.net/npm/sockjs-client@1.6.1/dist/sockjs.min.js";          File = "sockjs.min.js"      },
  @{ Url = "https://cdn.jsdelivr.net/npm/@stomp/stompjs@7.0.0/bundles/stomp.umd.min.js";   File = "stomp.umd.min.js"   }
)

$utf8NoBom = New-Object System.Text.UTF8Encoding $false

foreach ($lib in $libs) {
  $dest = Join-Path $vendor $lib.File
  Write-Host "Downloading $($lib.Url)"
  Invoke-WebRequest -UseBasicParsing -Uri $lib.Url -OutFile $dest
  $sha384 = [System.Security.Cryptography.SHA384]::Create()
  $bytes  = [System.IO.File]::ReadAllBytes($dest)
  $hash   = [Convert]::ToBase64String($sha384.ComputeHash($bytes))
  Write-Host ("  saved {0}  ({1} bytes)  SRI: sha384-{2}" -f $lib.File, $bytes.Length, $hash)
}

# --- index.html: CDN -> local ---
$indexPath = Join-Path $root "src\main\resources\static\index.html"
$html = [System.IO.File]::ReadAllText($indexPath)
foreach ($lib in $libs) {
  $html = $html.Replace($lib.Url, "/js/vendor/" + $lib.File)
}
[System.IO.File]::WriteAllText($indexPath, $html, $utf8NoBom)
Write-Host "index.html now loads the libraries from /js/vendor/"

# --- SecurityConfig.java: drop the CDN from the CSP ---
$cfgPath = Join-Path $root "src\main\java\com\kabul\labworkflow\security\SecurityConfig.java"
$cfg = [System.IO.File]::ReadAllText($cfgPath)
$cfg = $cfg.Replace("script-src 'self' https://cdn.jsdelivr.net;", "script-src 'self';")
[System.IO.File]::WriteAllText($cfgPath, $cfg, $utf8NoBom)
Write-Host "CSP updated: script-src is now 'self' only."
Write-Host "Done. Rebuild and restart the application."
