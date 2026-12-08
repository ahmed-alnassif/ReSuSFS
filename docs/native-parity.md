# Native ReSuSFS acceptance checklist

The app label is ReSuSFS. This is a contributor development build, not an
upstream-approved release. Package identity remains unchanged for updates.
This checklist describes the full target, not the capabilities of the preview.
The companion-only proposal is [draft PR #41](https://github.com/ahmed-alnassif/ReSuSFS/pull/41).

Reference: WebUI `page/{home,susfs,userhub,more}` and `utils` in ReSuSFS.
“Implemented” requires source; “verified” requires recorded execution of the
relevant flow. A successful APK build does not establish device behavior.

| Area | Required behavior | Current evidence / remaining work |
| --- | --- | --- |
| Home | Module/kernel status, capabilities and summaries | Read-only direct userspace queries, version/variant/features dialog, saved-entry tiles and enabled boot-entry summary implemented; host no-mutation tests pass; new Home UI device validation pending |
| Home | Built-in script enable/disable | All existing pre-made/UserHub scripts share the native UserHub saved boot controls, with a Home shortcut; deliberate single management surface, not duplicate editors |
| Home | Backup/restore, support and reboot confirmation | Home backup/support shortcuts and explicit More reboot confirmation implemented. Reboot dispatch tested only with an isolated stub; no physical reboot requested |
| SuSFS | Edit, import, count, save and apply sus_paths, sus_paths_loop, sus_maps, kstat_paths, open_redirect, uname, cmdline_bootconfig | Native text editors and explicit apply implemented; host file API tests pass. All seven native edit/import-action/count/save flows and apply/stage routing passed ConfigurationRunner on isolated Android files. Document results were supplied by a typed Intent monitor; actual platform picker and live kernel effects remain unverified |
| SuSFS | HIDE_SUS_MNTS_NON_SU, ENABLE_LOG, ENABLE_AVC_LOG_SPOOFING and apply | Dedicated saved toggle switches and raw editor implemented; client preservation/idempotence tests pass; native Android controls preserve unrelated settings, and early/late dispatch passed against a strict no-op backend |
| UserHub | List, create, import, edit, delete scripts and metadata | Native list/create/source-and-metadata editor/delete and tag editing passed on isolated Android data in version 8, with exact saved source and recovery checks. Large-file import handlers passed EditorRunner; actual platform document-picker interaction remains unverified |
| UserHub | Run with live output, exit status and scoped cancellation | Detached task backend and native polling/history implemented; host live-output/exit-code/process-group tests pass. Native live-output dialog, intermediate running output, true exit 7, scoped cancellation and history reconnect passed UserHubRunner on isolated Android data |
| UserHub | Post-fs-data and boot-completed toggles | Both native saved boot switches passed enable/disable and unrelated-entry preservation checks on isolated Android data; no physical boot exercised |
| UserHub | Minute/hour/daily scheduling and last-run result | Native scheduling implemented using existing sync backend; host validation tests pass. Native minute/hour/daily/off choices passed against isolated saved files and a no-op sync stub; no real cron scheduled execution exercised. Last-report display intentionally reflects legacy scheduler wrapper status, not guaranteed script exit |
| UserHub | Tags, search, name/enabled/mtime sort | Dedicated conflict-aware tag editor, whole-tag filter chips, debounced cache-only search and five sort modes implemented; sort persists; pure client model tests and native Android search/tag-filter/descending-sort/tag-edit flows pass; test restores prior sort preference |
| UserHub | Script and combined scheduler logs, clearing logs | Native per-script/combined log views and combined clear/recovery passed on isolated Android data. Version 8 fixes the blank empty-log display and adds a native regression check |
| More | Language selection and localized text | Native per-app picker and system-default choice implemented; reuses shared catalog with explicit English fallback. API 33+ uses Android LocaleManager; API 26–32 uses an asynchronously loaded app preference. French/Arabic resource selection and RTL page rendering passed on zeus; actual picker/recreation test passed on zeus, including persisted French/Arabic/system-default choices, RTL and preserved More page. Translation coverage is partial, not full localization |
| More | Usage, hiding and FAQ documentation | Native links to the same upstream documents implemented; browser-flow/device validation pending |
| More | Telegram, issues, diagnostic logs, support, credits and about | Native More menu, project links, credits/about, bounded client event log and diagnostic sharing implemented; installed in 0.4.0-dev; normal light/dark page captures completed; link/share subflows pending |
| More | Export and validated restore with rollback | Native picker handlers, full file-list review, export, reviewed-plan commit, pre-restore backup and guarded rollback implemented in source. 23 archive tests pass; isolated Android backend restore/rollback verified. Version 5 installed; native document-result handlers, preview/file list/restore/rollback passed against isolated Android data. Platform document-picker interaction remains unverified |
| Navigation | Four native pages, back behavior, unsaved edit handling | Home/SuSFS/UserHub/More navigation implemented. Native source/tag drafts, source selection, pending-save outcome and original conflict baseline survive actual Activity recreation; system Back confirmation passed. Process-death drafts and other dialog/form recreation remain incomplete |
| Presentation | ReSuSFS icon, system light/dark colors, accessibility, RTL/insets | Dynamic Material You colors and branding verified in 20 app-only captures on zeus: four pages in light/dark English, light French, dark Arabic and light English at 1.5× text. Native navigation touch-size assertions pass. TalkBack, extreme font sizes, editor RTL and broader inset cases remain unverified |
| Connection | Automatic entry/resume refresh and reusable async root shell | Implemented; host reuse/timeout tests pass and automatic on-entry root status caching verified on zeus; cached/current frames, actual warm-resume refresh, one root interpreter and read-error/malformed-response preservation/recovery passed TimingRunner; initial root approval itself is not exercised |
| Connection | Cached first render, stale/saved/active distinctions and actionable failures | Asynchronous durable status cache, timestamped observations and validated snapshot replacement implemented; saved/active policy distinction present; rendered cache/current observations and failure/cache-preservation checks passed on zeus; measurements exclude process startup and root-prompt time |
| Data coverage | Edit/import existing configuration and UserHub source beyond the prototype IPC ceiling | Staged-file transport supports 8 MiB UTF-8 files; host boundaries and native large-file save/import/conflict/queue tests pass. Binary/non-UTF-8 source is not editable; revision-only deletion remains available |
| Architecture | Policy text filtering belongs to UserHub | Core implementation/hook removed from this branch. Bundled adapter routes to optional UserHub script; no module/ delta against base |

## Native advantages to demonstrate

- Reuse one root process across operations: host test asserts one interpreter.
- Never replay timed-out mutations: host test checks a timed-out append occurs
  once, with an explicit unknown-outcome error and reconnect on the next request.
- Measure launch-to-cached-render and launch-to-current-status on device; record
  cold/warm results and root prompt effects. No performance claim before this.
- Provide safe restore preview, archive path checks and automatic rollback backup.
- Provide useful native file selection/sharing, editors and live task output.

## Release gates

Run `sh companion/test.sh` and `sh companion/build.sh`. Extend tests as backend
and client flows arrive. Preserve signing identity, record tool versions and
build inputs, and verify APK signing. Back up live client/backend before install.
Validate actual device identity first. Keep kernel/provider/root profiles and
bank configuration unchanged. Record device flow results and required user
interactions, including approvals; do not claim bank login tests without them.
Publish a companion-only contribution; do not enlarge the separate LKM or
UserHub policy-script proposals. Full parity requires every missing row above
to be implemented and exercised, with explicit hardware-dependent limitations.

## Current host validation

`companion/test.sh` runs the persistent root transport/client model tests plus fifty-one Python
backend tests. They cover file conflicts/recovery, invalid payloads/paths,
symlink rejection, exit-code dispatch, script listing without mutation,
boot-list preservation, schedule validation/replacement and guarded deletion.
They do not demonstrate Android UI behavior or scheduler execution on zeus.
Helpers in `companion/backend` are now bundled as APK assets and extracted asynchronously to private app storage; installed and smoke-tested on zeus in versionCode 3.

Task execution retains the original script path as `$0`; a source snapshot is
saved for inspection but is not executed, preserving sibling-path conventions.
Running tasks survive closing the output dialog and can be reconnected through
Recent tasks. Cancellation checks the recorded PID start time and process group;
it sends TERM to that group only, and cannot stop children that leave it.
The task output file has a POSIX file-size limit; live views show a bounded tail.
Document imports are read off the UI thread, limited to 8 MiB, decoded as UTF-8,
and opened for review. Importing never automatically runs or applies content.

The latest host run also passes nine provider/status-delegation tests and Java client
model tests (strict status reply validation, saved/runtime separation, toggle
comment preservation and idempotence). APK asset listing confirms all five
helpers are bundled. `git diff f73934c -- module` is empty. Live identity check:
zeus, sdk 36, boot complete; installed app at the start of validation was versionCode 2 / 0.2.0-dev.
The container-side `pm path` call failed with a Binder transaction error; this
is not evidence that the app is absent. Use the recorded host bridge if needed.

## Device validation: versionCode 3 / 0.3.0-dev

Installed over the previous build after verifying the signing identity matched
and retaining the previous APK/preferences for rollback. Android reported a cold
activity launch of 257 ms; this is not a root-connection latency measurement.
Private helper extraction and a newly written status preference establish that
automatic root connection succeeded without changing root grants. Its snapshot
reported loaded=1, contexts_supported=1, enabled=1, active_files=3, rules_match=1.
Eight preserved provider/coordinator/UserHub configuration file hashes matched.

In an isolated Android temporary data directory, the packaged helpers passed
config entry counting, base64 save/read, boot-list editing, detached task
execution with exit=7, and process-group cancellation ending in state=cancelled.
The UI hierarchy dump completed and showed the four native tabs and Connected
status on UserHub. These observations do not validate every UI interaction,
backup/restore, reboot restoration, or a new bank login. Working runtime files
and settings were not changed by these tests. Full parity remains incomplete.

Two consecutive local builds with the same signing identity compared byte-for-byte
identical after sorting compiler inputs and normalizing DEX ZIP timestamps. This
establishes repeatability in this environment, not across arbitrary tool versions.
The subsequent More-menu source changes were later installed with versionCode 4. They include upstream docs/support/credit links, diagnostics
sharing, bounded timing/exit-only client logs, compatibility subpages, navigation
back behavior and an unsaved-editor Back confirmation. Backup/restore and language
settings are still missing, and full UI/device acceptance remains incomplete.

## Material You design and versionCode 4

The requested Material You styling is implemented across dynamic color roles,
light/dark surfaces, typography, tonal/ripple actions, rounded dialogs, switches
and a labeled bottom navigation bar. The compact header retains the project icon.
See [design notes](native-design.md). Android automatic darkening was disabled
because actual dark-mode captures revealed it blacked out the icon; recapture
confirmed the icon renders correctly. UserHub management/search controls were
compacted after inspecting the first captures.

Version 0.4.0-dev is installed with the existing signing identity. A separate test
APK captured all four pages in both light/dark configurations, using only target
app views and read-only refreshes; the test package was removed afterward.
Representative Home, SuSFS, UserHub and More captures were visually inspected.
The eight provider/coordinator/UserHub file hashes remain unchanged. Full large
font-scale and TalkBack testing, editor/dialog subflows and remaining parity work
are still pending. Backup/restore implementation remains the next major gap.

Archive work now includes an unprivileged bounded tar.gz parser supporting USTAR,
GNU long names and PAX UTF-8 paths. It validates checksums/CRC and archive structure,
rejects traversal, links/special entries, duplicate/colliding paths and excessive
sizes, and removes partial staging on error. A root export/preview bridge works
only within a client transfer directory. Preview rechecks staged hashes and target
ancestors, records existing-file revisions, and does not modify live settings.
Eleven parser tests and six bridge tests pass. Native integration and transactional
restore/rollback are not yet implemented; this is not a completed backup feature.

## Archive commit/rollback and native integration (version 5 source)

The root bridge revalidates the reviewed plan while holding the companion write
lock, writes a pre-restore tar.gz and per-file recovery journal, and prepares
same-directory replacements. Individual files are renamed atomically; this is
not a global transaction across every file or an exclusion lock for other apps.
Normal failures trigger rollback. Manual rollback checks current hashes and
leaves external edits untouched. New files/directories are removed on rollback.
Restored scripts are not executed; kernel settings/schedules are not applied.
The native UI now has document export/import handlers, a bounded short preview
plus a complete lazy file-list view, explicit restore confirmation and rollback
of the last restore. These newer UI handlers have not been exercised on device.

The Android isolated-data smoke run passed export, restore, manual rollback,
injected-failure rollback, and stale-plan rejection. No live ReSuSFS data was
restored. The latest APK builds and 12 parser + 11 archive-bridge tests pass.
Remaining fault handling: a hard-killed companion writer can leave the shared
mkdir lock behind; automatic stale-lock recovery was not implemented at that checkpoint; the kernel-lock replacement below resolves new-writer stale locks. A transport timeout
never automatically retries a restore; its outcome must be inspected.

## Version 5 native archive acceptance and kernel locks

All companion configuration/UserHub/archive writers now share a kernel advisory
lock. Preview uses a separate per-transfer advisory lock. Host tests cover mutual
exclusion across APIs, preview contention, and SIGKILL between restore replacements,
followed by successful rollback and another write. Restore journals now record
prepared-file intent before copying, so interrupted preparation can be cleaned up.
Existing legacy mkdir locks are reported for inspection rather than blindly erased.

The first Android native import test caught a portability error: Android mksh
closed persistent lock descriptors on exec, so the external flock process saw a bad
descriptor. Explicit self-duplication when invoking flock fixed it. Android temporary
file probes confirmed the difference; the complete native archive acceptance then
passed with the installed APK. Host lock tests remain green as well.

A signature-matched test APK redirects only archive operations to app-private
synthetic configuration. It exercises native export/document-result handling,
validated import preview, the full file list, both restore confirmations, restored
contents/new files, and UI rollback. It verifies unrelated fixture data and previous
client preferences are preserved, then removes the fixture/wrapper and test package.
The flow used one root interpreter. Launch-to-ready observation was 697 ms including
test settling; this is not a precise first-frame or root-only benchmark. Real Android
document-picker interaction was not driven; the test supplied file document results.
That platform interaction remains explicitly unverified.

After acceptance, eight live provider/coordinator/UserHub file hashes matched, the
test-only restore preference was absent, and normal automatic status still reported
loaded=1, enabled=1, active_files=3, rules_match=1. No live restore or bank login was
performed. The full app goal remains active: language settings, remaining Home/status
features, tag controls/last-run summaries, and broader UI/accessibility checks remain.

## Version 6 source: Home/status and UserHub refinements

The status API queries userspace version, variant and enabled features directly;
it never invokes the core status-report command, which writes module.prop. It
reads literal configured binary paths without sourcing module code, counts saved
entries and distinct enabled boot choices, and reports module disable state.
Nine isolated status/provider tests pass, including no-mutation and reboot-stub
dispatch. The Home UI now shows capabilities and summary tiles with navigation.
Full saved-configuration application and explicit schedule sync delegate to the
existing core only after a user action. Those operations/reboot were not run on
live zeus. The obsolete WebUI force-update button has no matching core CLI case;
no equivalent nonfunctional updater is added to the companion.

UserHub now has an immutable, host-tested client model; whole-tag filters;
conflict-aware tag editing that preserves script bodies; debounced local search
without root I/O; persistent sorting; compact actions and saved boot switches.
The backend scans cron.log once for latest END records. They are explicitly
labeled scheduler reports because the legacy core run-script wrapper can report
success even after a script fails; native manual tasks retain their actual exit.
Model tests cover Unicode tags/search, exact-tag matching, sort modes and source
preservation. The version 6 APK builds, but these newer screens are not installed
or device-validated yet. Language settings and broader acceptance remain pending.

## Version 6 staged editor transport and native acceptance

The native editor, text import, toggle writer and tag writer now transfer data
through pre-created app-private files, keeping payloads out of command arguments.
The size limit is 8 MiB UTF-8, matching the archive per-file limit. Readers verify
snapshot hashes; writers retain revision checks and recovery copies and preserve
existing ownership/mode. Encoding, file I/O and metadata transforms run on the
worker. Root I/O has an explicit main-thread guard. Concurrent requested work is
queued, and the editor cannot be modified/closed during its pending save.

Host tests exercise files beyond the shell argument ceiling, UTF-8/CRLF exactness,
malformed encoding, byte-size limits, symlinks, conflicts, backups and mode
preservation. Android EditorRunner passed against isolated app-private fixtures:
large-file editing/save, queueing behind active I/O, preserved executable mode,
external-write conflict without clobbering, unsaved Back confirmation, large
synthetic document import/save, rejected main-thread root I/O, and one root shell.
The platform picker itself was bypassed via synthetic document results. The test
APK and fixture were removed afterward; version 6 remains installed.

Normal status now reports SUSFS v2.4.0 / GKI-LKM, 11 reported features, one enabled
boot entry, and three active policy views with matching rules. Ten preserved
provider/module/UserHub hashes (including module.prop and the exact provider KO)
matched after testing, demonstrating read-only status did not rewrite metadata.
The latest source additionally bounds size before hashing oversized editor input
and confines metadata edits/reads to the leading comment header, preserving
metadata-looking text inside script bodies/heredocs. Those final hardenings pass
host tests and build; they await the next app update. Language settings, broader
UserHub UI flows, picker/share interactions and accessibility acceptance remain.

## Material You and localization validation (version 7)

Installed `0.7.0-dev` using the retained signing identity after backing up the APK
and preferences. Twenty app-only captures exercised all four pages under five
Activity configurations: light/dark English, light French, dark Arabic and
English at 1.5× text. Shared French/Arabic resources, unknown-text fallback,
Arabic RTL configuration and navigation touch targets passed assertions. Visual
inspection of Arabic Home and large-text More confirmed mirrored navigation,
wrapped text and dynamic system colors. These tests override only the tested
Activity configuration; system language/theme/font settings remain untouched.

Four locale-generation tests cover shared-catalog wiring, incomplete-catalog
fallback, deterministic output and Android/XML escaping. Translation coverage is
reported in `.build/generated/i18n-report.json`; some upstream catalogs are empty,
and new native-specific captions fall back to English. Six common captions have
contributor draft translations in `companion/locales/common.json`; language review
is still needed. No script source, file paths or user metadata are translated.
The actual native language picker passed French, Arabic and system-default choices
on zeus with persisted per-app locales, Activity recreation, preserved More page and
selected-language resources. The original app language was restored afterward.
The API 26–32 language preference route has not been exercised on hardware.

All ten protected provider/core/policy files retained their pre-update SHA-256
hashes. No reboot, kernel-setting apply, bank login or profile change was tested.
The installed app remains a contributor build and full acceptance is incomplete.

`companion/build.sh` now emits `dist/build-manifest.json`: source/catalog hashes,
SDK/D8 and host-tool hashes/versions, build parameters, public signing-certificate
digest and final APK hash. It excludes the signing key. A rebuild of version 7
with the retained key and current toolchain produced the same APK SHA-256:
`83a3136a75643c07a0c7b4fce4aad8c2b9e478112c918a8c703c10756d71c3a0`.
This demonstrates repeatability in this environment, not cross-toolchain identity.

## Native UserHub acceptance (version 8)

UserHubRunner exercised the actual native controls against synthetic app-private
scripts and configuration. List/search/whole-tag filter/descending sort,
create/source save/tag edit/delete/recovery, both boot switches with unrelated
entry preservation, minute/hour/daily/off schedule expressions, isolated sync,
per-script and combined logs, clearing with recovery, and the explicit empty-log
state all passed. A real detached task produced intermediate live output then
exit 7; a second task was cancelled before its final payload, and history reopened
the first result. The entire sequence used one root interpreter. The sort
preference and helper routing were restored, and fixtures/test APK were removed.

The scheduler was a strict fixture-only sync stub. No script was added to real
boot lists or cron; no real kernel setting or banking profile was changed. This
proves native control/adapter wiring and detached execution, not physical boot or
scheduled execution of the live module. Platform document-picker UI is still a
separate acceptance gate. The empty-log fix treats framing-only/whitespace output
as empty while preserving nonempty log text.

## Native configuration acceptance (version 8)

ConfigurationRunner passed all seven native saved-file editors, import actions,
entry counts and per-key apply/stage routing. Imported/saved UTF-8 bytes were
checked by SHA-256. All three saved toggle controls preserved unrelated text;
both early and late toggle dispatch reached the fixture backend. Typed document
intent interception supplied synthetic results, so this does not exercise the
platform picker. Apply dispatch used a strict no-op backend and never reached
real kernel settings. Fixtures and the test APK were removed afterward.

The installed APK matched the version-8 build, and all ten protected provider,
core and policy file hashes were unchanged after both native acceptance suites.

## Contribution and build checkpoint

The tested tree is published separately in draft PR #41 against `dev`, on
`nataphon-ktsystems:companion/native-app`. It has no net module change against the
branch base; existing UserHub PR #40 and the independent LKM proposal are unchanged.
The development history remains preserved on `companion/native-preview`; the
contribution starts with a clean companion-only commit.

A repeat version-8 build with the retained local signing key produced the same
APK SHA-256 as the installed/tested artifact:
`21aa830677a37a016b69389064364b779324f2d4584004736bc5fd121927a4d9`.
The ignored build manifest records the inputs/toolchain. No cross-toolchain
reproducibility claim is made.

The first upstream Actions run
[48010901069](https://github.com/ahmed-alnassif/ReSuSFS/actions/runs/48010901069)
reported `action_required` and ran no jobs. Local host/device results above do not
establish a passing remote CI run. The draft remains incomplete pending the
remaining acceptance gates, including real document picker/share flows, process-death drafts and other form lifecycle cases, actual picker/share flows,
and broader accessibility checks. Editor configuration recreation and
Activity-level cached/current/resume timing are now covered below.

## Editor lifecycle implementation and acceptance (version 9)

Source and tag editors share the retained EditorSession model. The model keeps
text, selection, the original conflict baseline and a pending result through
configuration recreation; large text is never placed in a Bundle. Save work
captures its helper directory before queueing and completes the model even if the
submitting Activity is destroyed. The new screen consumes the outcome once.
Old observers detach without detaching the new screen. A replacement screen never
submits the old write again. System Back and Cancel stay blocked until save
completion is delivered and request confirmation before discarding unsaved text.

The native editor test passed large UTF-8/CRLF text and selection retention,
recreation during a save queued behind other I/O, exactly one write invocation,
success delivered to the replacement screen, external-edit conflict after
recreation, system Back confirmation, exact file mode/bytes and the main-thread
root-I/O guard. UserHubRunner passed tag-draft/single-line retention through actual
recreation along with its existing fixture-only management/task flows. Each
Activity reused one interpreter; a new Activity owns a new interpreter. Normal
warm resume reuses the same Activity/session.

After a successful module refresh, the active UserHub or SuSFS page reloads its
saved data automatically. A retained tag filter is not reset just because the
new Activity has not loaded its script list yet.

No durable process-death draft journal is implemented. Missing retained editor
state causes an explicit interrupted-editor warning and no automatic retry.
Other forms/dialogs and generic in-flight mutation outcomes across recreation
still need review; the source/tag editor result mechanism does not establish
those behaviors. Real picker/share and broader accessibility gates remain open.

## Version-9 render observations and final device gate

A representative version-9 suite observed these actual drawn frames with the
existing root grant (milliseconds):

| Observation | Time |
| --- | ---: |
| Activity creation to first/cached-data frame | 63 |
| Activity creation to current-status frame | 480 |
| Warm resume to previous-data frame | 11 |
| Warm resume to refreshed-status frame | 363 |

The same suite passed backend read-failure and malformed-reply injection without
replacing the valid snapshot, timestamp or persistent cache; normal refresh
recovered. Entry and actual Home/resume used one interpreter. These are
Activity-level observations including test overhead, excluding process startup
and root-approval latency; they do not establish a WebUI speed advantage.

The installed final APK contains a small additional Back guard that blocks close
until the completed save result has reached the UI. It is byte-identical across
two builds in the retained local toolchain, SHA-256:
`a862f205b53bdd76c710450229729b07ac61bc9c49b2e6349774f4348557981a`.
All ten protected file hashes remained unchanged and synthetic fixtures were
removed. Its focused interactive rerun remains pending: diagnostics established
that Android was Dozing, screen off because of timeout, secure keyguard showing,
and SystemUI NotificationShade covering the app. The missing-window results do
not establish an editor regression or a passing final rerun.

The separate test instrumentation now requires an interactive, normally unlocked
phone before starting UI validation and sets KEEP_SCREEN_ON on test Activity
windows. It does not change authentication or global timeout/power settings.
Editor recreation waits inspect the actual operation state rather than relying
on a potentially not-yet-created view. These test changes compile; their final
on-device execution is pending normal user unlock. The draft remains open and
full parity is not claimed.
