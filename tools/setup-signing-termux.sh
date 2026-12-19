#!/data/data/com.termux/files/usr/bin/bash
# One-time setup on the owner's Android phone. Never upload a private key to
# the repository itself or paste a password into chat. Run interactively.
set -euo pipefail
umask 077
repo='hhyk-627/mtv-browser'
secret='MTV_SIGNING_BUNDLE'

for c in gh keytool python; do
  if ! command -v "$c" >/dev/null 2>&1; then
    echo "필요한 도구가 없습니다: $c"
    echo 'Termux에서 pkg install -y openjdk-17 gh python 실행 후 다시 시도하세요.'
    exit 1
  fi
done

if ! gh auth status --hostname github.com >/dev/null 2>&1; then
  echo 'GitHub 본인 계정에 로그인합니다. 인증 코드는 공식 GitHub 화면에만 입력하세요.'
  gh auth login --hostname github.com --web --git-protocol https
fi
permission="$(gh repo view "$repo" --json viewerPermission --jq '.viewerPermission')"
if [[ "$permission" != ADMIN ]]; then
  echo "이 저장소의 관리자 계정으로 로그인해야 합니다: $repo"
  exit 1
fi
secret_names="$(gh secret list --repo "$repo" --json name --jq '.[].name')"
if grep -Fxq "$secret" <<<"$secret_names"; then
  echo '영구 서명 Secret이 이미 있습니다. 기존 키를 덮어쓰지 않습니다.'
  echo 'GitHub Actions에서 Build MTV APK를 실행해 주세요.'
  exit 0
fi

private_dir="$HOME/MTV-signing-backup"
keystore="$private_dir/mtv-release.p12"
mkdir -p "$private_dir"
chmod 700 "$private_dir"
# A password-protected backup outside Termux is necessary before setting a
# long-lived key; removing Termux would otherwise erase the only local copy.
downloads="$HOME/storage/downloads"
if [[ ! -d "$downloads" || ! -w "$downloads" ]]; then
  echo '암호로 보호된 서명 키 백업을 위해 Termux 저장공간 접근이 필요합니다.'
  echo 'termux-setup-storage 실행 후 Android 권한을 허용하고 이 스크립트를 다시 실행하세요.'
  exit 1
fi
backup="$downloads/MTV-release-backup.p12"
if [[ -e "$backup" && ! -f "$keystore" ]]; then
  # Recover from a previous setup attempt rather than accidentally making a new key.
  cp "$backup" "$keystore"
  chmod 600 "$keystore"
fi

if [[ -f "$keystore" ]]; then
  echo '기존 휴대폰 서명 키를 재사용합니다.'
else
  echo '새 영구 서명 키를 생성합니다.'
  echo '기존 디버그 앱과 서명이 다르면 최초 1회 재설치가 필요하며 기존 앱 삭제 시 기록이 사라집니다.'
  echo '지금은 기존 앱을 삭제하지 않습니다.'
  read -r -p '영구 서명 키 생성에 동의하면 YES 입력: ' answer
  [[ "$answer" == YES ]] || { echo '취소했습니다.'; exit 0; }
fi

read -r -s -p '서명 키 비밀번호 (영문/숫자/기호 12자 이상): ' password
printf '\n'
ascii_pattern='^[ -~]+$'
if [[ ${#password} -lt 12 || ! "$password" =~ $ascii_pattern ]]; then
  echo '12자 이상의 출력 가능한 ASCII 문자로 입력해 주세요.'
  exit 1
fi
if [[ ! -f "$keystore" ]]; then
  read -r -s -p '비밀번호 다시 입력: ' password_again
  printf '\n'
  [[ "$password" == "$password_again" ]] || { echo '비밀번호가 일치하지 않습니다.'; exit 1; }
  unset password_again
fi
export MTV_SETUP_PASSWORD="$password"
unset password
trap 'unset MTV_SETUP_PASSWORD' EXIT

if [[ ! -f "$keystore" ]]; then
  # Generate to a temporary file first: a failed keytool run cannot leave a
  # partial keystore at the final backup path.
  tmpdir="$(mktemp -d "$private_dir/keygen.XXXXXXXX")"
  keytool -genkeypair -keystore "$tmpdir/release.p12" -storetype PKCS12 \
    -storepass:env MTV_SETUP_PASSWORD -keypass:env MTV_SETUP_PASSWORD -alias mtv \
    -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=MTV'
  mv "$tmpdir/release.p12" "$keystore"
  rmdir "$tmpdir"
fi
keytool -list -keystore "$keystore" -storepass:env MTV_SETUP_PASSWORD -alias mtv >/dev/null

if [[ -e "$backup" ]]; then
  if ! cmp -s "$keystore" "$backup"; then
    echo '다른 이름의 서명 키 백업이 이미 있습니다. 기존 키를 덮어쓰지 않습니다.'
    exit 1
  fi
else
  cp "$keystore" "$backup"
fi
cmp -s "$keystore" "$backup"
echo "암호로 보호된 키 백업: Download/MTV-release-backup.p12"
echo '이 파일과 비밀번호를 안전하게 보관하세요. 파일/암호를 채팅으로 보내지 마세요.'

# GH CLI encrypts the secret locally. The plaintext JSON is only piped into
# gh's stdin; no secret file is created and nothing is printed to the screen.
python - "$keystore" <<'PY' | gh secret set "$secret" --repo "$repo"
import base64, json, os, pathlib, sys
password = os.environ["MTV_SETUP_PASSWORD"]
bundle = {
    "keystore": base64.b64encode(pathlib.Path(sys.argv[1]).read_bytes()).decode("ascii"),
    "storePassword": password,
    "keyAlias": "mtv",
    "keyPassword": password,
}
json.dump(bundle, sys.stdout, separators=(",", ":"))
PY
unset MTV_SETUP_PASSWORD
echo 'MTV 영구 서명 키 등록 완료.'

# Start the existing workflow only after the secret has been set successfully.
# If token permissions forbid dispatch, the owner can use GitHub Actions UI.
if gh workflow run build.yml --repo "$repo" --ref main; then
  echo 'GitHub 정식 APK 빌드를 시작했습니다.'
else
  echo '서명 등록은 완료했습니다. GitHub → Actions → Build MTV APK → Run workflow를 실행하세요.'
fi
echo 'MTV_SIGNING_SETUP_COMPLETE'
