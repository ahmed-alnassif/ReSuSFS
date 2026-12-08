# Native ReSuSFS: ownership and branding

The app display name is **ReSuSFS**, as requested. This is a contributor development
build, not an approved official release. The icon is the repository's own
`assets/icon.png`; Material You colors and WebUI fallback colors are retained.
The development package `io.github.nataphon_ktsystems.resusfs.companion` remains
unchanged for data/signature/root-approval continuity. No signing key is committed.

The companion packages its shell helpers as APK assets and extracts them into its
private app files directory asynchronously. It does not install boot hooks, load a
kernel, replace module files, assign root grants or edit KernelSU app profiles.
Normal root-manager approval is required. The existing WebUI remains available.

- The existing ReSuSFS backend owns SuSFS operations and scheduler integration.
- UserHub owns scripts and boot/schedule lists under `/data/adb/ReSuSFS`.
- Policy text views are an optional UserHub script. The client adapter merely
  forwards commands to `scripts/ReSuSFS_policy-text-views.sh`; it contains no
  filtering implementation, default rules, or independent restoration mechanism.
- The provider owns context-hiding hooks and its saved SELinux type list. Client
  edits delegate to that provider's existing helper.
- The phone's exact Requiem LKM/coordinator is outside this contribution.

Saved settings and a successful command are not proof of kernel acceptance or
bank compatibility. Cached observations carry their previous check time and are
refreshed on entry/resume. No bank credentials or private signing material belong
in diagnostics. See [the parity checklist](native-parity.md) for incomplete work
and device validation gates; old preview validation does not validate this build.
