# ReSuSFS native app (contributor development build)

A native Home / SuSFS / UserHub / More client, using ReSuSFS branding and normal
root approval. It is under development and does not yet replace every WebUI flow.
See [feature parity and validation gates](../docs/native-parity.md) and
[ownership](../docs/companion-ownership.md).

The APK bundles its own root shell API helpers in private app storage. There is no
core-module patch, provider replacement, WebView, background service, automatic
root grant, or network permission. Existing ReSuSFS and provider operations remain
the owners of their settings. Optional policy text controls route to the UserHub
script; import and enable that script through UserHub for boot restoration.

## Build and test

Requires Java 17+, Python 3, Android SDK platform 34 and D8 from build-tools 36.0.0,
plus native-host `aapt2`, `zipalign`, `apksigner`, and `zip` on PATH. The Android SDK
native binaries may be incompatible with arm64 Linux; native-host tools are used.

```sh
sh companion/test.sh
sh companion/build.sh
```

The output is `companion/dist/resusfs-companion-debug.apk`. The development signing
key is generated once in ignored `companion/.build/`; retain it for update
continuity. No APK or signing key is committed. Do not install a new key over an
existing app without planning its data/root-approval migration.

Host tests cover transport reuse, timeout non-replay, status parsing, toggle edits,
file conflicts/recovery, validation, provider delegation, boot/schedule lists,
logs, task output/exit status, and process-group cancellation. They do not prove
Android UI behavior, kernel acceptance, scheduler execution, accessibility,
reboot restoration, or bank login. Those require explicit on-device evidence.

Build input lists are sorted, DEX ZIP timestamps are fixed, and ZIP extra metadata
is omitted. Two consecutive local builds with the retained signing key have
compared byte-identical. Cross-environment reproducibility still requires matching
the documented toolchain; no claim is made for arbitrary SDK/tool versions.

## Backup and restore (development)

More → Backup and restore opens native document selection. Exports use the WebUI
compatible tar.gz layout. Imports are validated unprivileged and reviewed before
root writes; the preview can list every file. Restore retains a pre-restore
archive and per-file journal. A failed normal operation rolls back, and the last
restore can be reverted while preserving externally changed files. Restoring
saved files does not execute scripts, apply kernel settings, or sync schedules.

Imports are limited to 32 MiB compressed/expanded data, 8 MiB per member and 2,048
archive entries. Links and special entries are rejected. Internal companion
runtime/recovery files are excluded from exports. Native document-result handlers, preview, restore and rollback passed on isolated
Android data; actual platform document-picker interaction remains unverified; see the parity checklist for exact
host/Android evidence and remaining crash/lock handling.

Writers use kernel advisory locks (Toybox/BusyBox flock) that release with process
exit. Android shell descriptor passing is explicit. Host SIGKILL recovery tests
cover an interrupted restore followed by guarded rollback. Legacy preview directory
locks are not automatically deleted without inspecting the old writer.

`sh companion/androidTest/build.sh` also builds ArchiveRunner. Its native archive
acceptance redirects archive operations to synthetic app-private data and restores
the previous client preference/backend routing afterward. It never restores live
ReSuSFS configuration. Keep this test APK separate from the app and remove it after
validation; it is not shipped as a user feature.

## Text editor transport

Configuration/script text uses app-private staged files rather than large shell
arguments. UTF-8 imports and edits support up to 8 MiB, preserve CRLF/no-final-line
endings, and reject invalid encodings. Existing ownership/mode is retained on save;
revision conflicts preserve external edits. Payloads/command arguments are not
included in client event logs. Root and file I/O run on the serialized worker.
Android EditorRunner validates the large-file/import/conflict/queue and main-thread
root-I/O guard against synthetic private data; it does not alter live settings.

## Language and Material You

The four pages use system dynamic color on Android 12+, with light/dark fallback
palettes on older versions. Native navigation mirrors in RTL layouts; source
editors remain left-to-right. The More page offers per-app language selection and
system default. Android 13+ owns the persistent locale through LocaleManager;
older versions load the private preference off the UI thread.

Native resources reuse the repository's shared WebUI catalogs. Many catalogs are
incomplete, and captions without translations fall back to English. Build-time
coverage is in `.build/generated/i18n-report.json`. Contributor draft translations
for six common captions live in `locales/common.json`; these need language review.
User text and paths are never translated. LanguageRunner tests actual French,
Arabic and system-default selection reversibly; DesignRunner accepts `locale`,
`mode` and `fontScale` arguments for app-only captures without system-setting changes.

## Build provenance

Each build emits `dist/build-manifest.json`, including source/catalog hashes,
build-tool hashes/versions, SDK/D8 hashes, parameters, APK hash and the public
signing-certificate digest. The signing key is never read by the manifest tool.
Retain your ignored debug keystore to update your installation and compare
repeated builds. Verified byte identity applies to the recorded local environment;
identical output across different SDK/JDK/host versions is not established.

## Native control acceptance

UserHubRunner validates create/edit/delete/recovery, search/tags/sort, boot-list
switches, schedule choices, logs, live task output/exit/cancellation/history and
root-interpreter reuse using synthetic private data. Schedule sync is stubbed.
ConfigurationRunner covers all seven editors/import actions/counts and apply/stage
routing plus saved toggle controls. Apply is strictly stubbed; document results
are supplied by a typed Intent monitor. These tests do not validate the platform
picker, real cron execution or live kernel effects. Each runner restores helper
routing/preferences it changes and removes its fixtures; remove the separate test
APK after validation. See the acceptance checklist for the exact device evidence.

## Editor lifecycle and connection measurements

Source and tag dialogs share an in-memory EditorSession. Configuration recreation
retains the text, selection, original file revision and pending save result. A
queued write keeps its original helper directory, completes once, and reports its
result to the replacement screen. The old screen detaches its observer. System
Back and Cancel request confirmation before discarding changes; both stay blocked
while save completion is awaiting delivery. Large editor text is excluded from
Bundle state.

This retention covers configuration changes, not process death. There is no
on-disk draft journal yet. If Android restores an editor screen without its model,
the app warns that unsaved edits may be lost and an interrupted save may have
completed; it never resubmits that save automatically. Other dialog/form lifecycle
cases remain in the acceptance checklist.

EditorSessionTest covers completion across detached observers, stale/duplicate
completion rejection, one-time outcome consumption, and retained source/tag
conflict baselines. EditorRunner and UserHubRunner additionally exercise actual
Activity recreation. TimingRunner observes rendered cached/current-status frames
and a real Home/resume cycle, asserts one reused root interpreter, injects private
read failures/malformed replies, and checks snapshot/cache preservation and
successful recovery. Its Activity-level measurements exclude process startup and
root approval, include test overhead, and are not a WebUI speed comparison.

Interactive test runners require a normally unlocked, interactive phone and keep
only their test Activity windows awake. They fail early on a locked/sleeping phone;
they do not dismiss secure keyguard or alter authentication/global timeouts. Do
not interpret a SystemUI-covered window as evidence that the target editor failed.
