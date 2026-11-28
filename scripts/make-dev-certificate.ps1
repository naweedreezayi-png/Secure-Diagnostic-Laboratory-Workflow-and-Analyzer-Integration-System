# Creates a self-signed PKCS12 keystore for LOCAL testing of HTTPS (browsers will warn
# about it - that is expected for a self-signed certificate).
#
#   .\scripts\make-dev-certificate.ps1 -Password "choose-a-password"
#   $env:SPRING_PROFILES_ACTIVE = "https"
#   $env:SSL_KEYSTORE_PASSWORD  = "choose-a-password"
#   $env:CORS_ALLOWED_ORIGINS   = "https://localhost:8082"
#   mvn spring-boot:run          # then open https://localhost:8082
param(
    [Parameter(Mandatory = $true)][string]$Password,
    [string]$Path = ".\data\labkeystore.p12"
)

New-Item -ItemType Directory -Force -Path (Split-Path $Path) | Out-Null
keytool -genkeypair -alias lab -keyalg RSA -keysize 2048 -validity 365 `
    -storetype PKCS12 -keystore $Path -storepass $Password `
    -dname "CN=localhost" -ext "SAN=dns:localhost,ip:127.0.0.1"
Write-Host "Keystore written to $Path"
