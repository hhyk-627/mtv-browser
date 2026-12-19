# Run on your own Windows PC. Requires JDK keytool and GitHub CLI (gh).
# Uses your own GitHub login, never asks you to send signing credentials to chat.
# The keystore is kept locally for backup; the signing bundle is sent directly to a GitHub Actions secret.
$ErrorActionPreference = 'Stop'
$repo = 'hhyk-627/mtv-browser'
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Install GitHub CLI first: winget install --id GitHub.cli -e' }
if (-not (Get-Command keytool -ErrorAction SilentlyContinue)) { throw 'Install JDK 17 first: winget install --id EclipseAdoptium.Temurin.17.JDK -e ; restart PowerShell.' }
gh auth status
if ($LASTEXITCODE -ne 0) {
    gh auth login --hostname github.com --web --git-protocol https
    if ($LASTEXITCODE -ne 0) { throw 'GitHub login failed.' }
}
$permissions = gh repo view $repo --json viewerPermission --jq '.viewerPermission'
if ($LASTEXITCODE -ne 0 -or $permissions -ne 'ADMIN') { throw "Log in with the administrator account for $repo." }
$folder = Join-Path $env:USERPROFILE 'MTV-signing-backup'
New-Item -ItemType Directory -Path $folder -Force | Out-Null
$file = Join-Path $folder 'mtv-release.p12'
# Never overwrite an existing secret/key accidentally. GitHub returns secret names only.
$existing = gh secret list --repo $repo --json name --jq '.[].name'
if ($LASTEXITCODE -ne 0) { throw 'Unable to check Actions secrets.' }
if ($existing -contains 'MTV_SIGNING_BUNDLE') { throw 'Signing is already configured. Do not replace the key. Use the existing setup.' }
if (Test-Path $file) {
    Write-Host "Reusing the existing local key at $file"
} else {
    Write-Host 'A new permanent MTV signing key will be created. Keep this file and password safely.'
}
$secure = Read-Host 'Choose/enter the keystore password (at least 12 ASCII characters)' -AsSecureString
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try { $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
if ($password.Length -lt 12 -or $password -match '[^\x20-\x7E]') { throw 'Use at least 12 printable ASCII characters.' }
try {
    $env:MTV_SETUP_PASSWORD = $password
    if (-not (Test-Path $file)) {
        keytool -genkeypair -keystore $file -storetype PKCS12 -storepass:env MTV_SETUP_PASSWORD -keypass:env MTV_SETUP_PASSWORD -alias mtv -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=MTV'
        if ($LASTEXITCODE -ne 0) { throw 'Key generation failed.' }
    }
    keytool -list -keystore $file -storepass:env MTV_SETUP_PASSWORD -alias mtv | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Wrong password or wrong signing key.' }
    $bundle = @{
        keystore = [Convert]::ToBase64String([IO.File]::ReadAllBytes($file))
        storePassword = $password
        keyAlias = 'mtv'
        keyPassword = $password
    } | ConvertTo-Json -Compress
    $bundle | gh secret set MTV_SIGNING_BUNDLE --repo $repo
    if ($LASTEXITCODE -ne 0) { throw 'Unable to configure signing secret.' }
    Write-Host "Signing setup completed. Backup: $file"
    Write-Host 'Keep the keystore AND password separately and securely. Never commit them to GitHub.'
    Write-Host 'Start Build MTV APK from GitHub Actions. The workflow will publish a signed Release.'
} finally {
    Remove-Item Env:MTV_SETUP_PASSWORD -ErrorAction SilentlyContinue
    $password = $null
    $bundle = $null
}
