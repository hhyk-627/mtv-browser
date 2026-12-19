# MTV in-app updates (v1.0.27+)

The app checks the latest public GitHub Release only when the user presses
**설정 → 최신 버전 확인**. If a newer release is available, **앱 업데이트** downloads
the versioned APK after confirmation, validates its size, SHA-256, package name,
version code and signing certificate, then opens Android's normal installer.
It does not perform silent installs. Android 8+ may ask the user to allow
installation from MTV once; Play Protect / system warnings may still appear.

## One-time signing configuration

Versions 1.0.26 and earlier were built as ordinary debug APKs. A signed release
may have a different certificate from the installed debug version; Android will
reject an in-place update with a different signing certificate. The app never
automatically uninstalls the existing installation. If the old private key is
unavailable, a one-time reinstall with the new release is required. Uninstalling
deletes local watch history and settings. Keep the new signing key permanently.

If you already have a verified persistent key matching your installation, use
that key instead; configure the Actions secret directly with the same schema.
Do not publish the signing key or its password in source code or chat.

For a new permanent key on Windows, install GitHub CLI and JDK 17 if needed,
then run the repository's `tools/setup-signing.ps1` on your own PC. It prompts
for a password, generates/reuses the local PKCS12 key, and sends a JSON bundle
directly to the repository's encrypted Actions secret `MTV_SIGNING_BUNDLE`.
Back up the keystore and its password securely. The script refuses to overwrite
an existing secret. No signing key is included in the source or APK.

Start **Actions → Build MTV APK → Run workflow → main** after creating the secret.
While it is absent, the workflow produces only the existing debug test artifact
and does not publish a public update. When configured, it produces a non-debuggable
signed release, uploads it, and publishes its APK and `mtv-update.json` under
a unique version tag. Never overwrite a published release. Bump both versionName
and versionCode for the next version.

Install the signed release once on each device. Future updates with the same
signing certificate can preserve local data. Initial and subsequent installs
still require Android's confirmation; an Android device's installer limitations
may prevent sideloaded updates. Installation and data preservation must be
validated on physical devices.

## V1.0.28 security changes

Main-frame WebView navigation is limited to the exact HTTPS site authority.
Cleartext HTTP and mixed content are blocked; valid HTTPS media/poster resources
remain supported, and TLS errors are never accepted. Browser-local media URLs
remain supported in embedded frames. Safe Browsing, local-file restrictions
and denied camera/microphone/location requests are retained. These controls
reduce risk; they do not make third-party web content inherently trustworthy.

The updater checks the published signer fingerprint against the installed
certificate before offering a newer release, then checks the APK again after
hash verification. Completed versioned APK downloads are cleaned when the
installed version advances; legacy/unversioned files expire after 24 hours.
The CI release check rejects debuggable APKs, unexpected permissions, signer
changes and version downgrades. Play Protect and Android installer confirmations
remain enabled; this change does not suppress or bypass their decisions.

Validate 1.0.27 → 1.0.28 in place on a physical device, including Android's
installer outcome, watch-history/settings persistence, search, posters, episode
playback and fullscreen/remote controls. If secure navigation blocks an
essential HTTP-only resource, investigate the source and use a secure endpoint
rather than weakening the whole WebView policy.
