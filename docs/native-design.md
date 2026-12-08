# Native Material You design

The display name is ReSuSFS and the project icon is retained. The interface uses
native Android views and a Material You visual system; it does not embed WebUI or
claim to bundle Google's Material Components library.

On Android 12+, primary, primary-container, on-container, surface, background,
primary/secondary text and outline roles come from the system wallpaper palette.
Older Android versions use ReSuSFS WebUI fallback colors. Light/dark mode follows
the app configuration. Dialogs and native edit/selection accents are themed too.

- Compact branded top bar and bottom navigation for four destinations.
- Selected navigation indicators, 24 dp icons and text labels; selected state and
  accessible destination names are exposed to accessibility services.
- Rounded 24 dp surfaces, tonal pill actions with ripple feedback, and 28 dp
  dialog backgrounds.
- Actions have at least 48 dp touch height; navigation items at least 64 dp.
- Typography uses sp and layout heights can grow with system font scaling.
- UserHub management commands are grouped in an action menu, leaving more space
  for the script list. No functionality is removed for visual simplicity.
- Connection updates use a polite accessibility live region.

## Device design validation

`sh companion/androidTest/build.sh` builds a separate signature-matched test APK.
Its instrumentation navigates only the target app's four tabs, waits for read-only
refreshes, and draws those views into app-private PNGs. Light/dark overrides apply
to test activity instances, not global device settings. The runner does not apply
SuSFS settings or open bank apps. It is not included in the production APK.

Run the test APK only after installing the corresponding companion APK. Invoke
`am instrument -w -e mode light` (and dark) with the test package's DesignRunner.
Optional `-e locale ar` or `-e locale fr-FR` and `-e fontScale 1.5` exercise
translation resources, RTL layout and larger typography without global changes.
Inspect the resulting screenshots rather than assuming a passing build proves
visual quality. Capture outcomes and remaining accessibility checks in the parity
checklist. This does not substitute for TalkBack or every editor/dialog flow.

## Per-app language

The native language picker uses the same language names and shared translation
catalogs as the WebUI. English fallback is explicit because those catalogs and
native-specific captions are incomplete. Source editors are forced LTR; user
metadata is not translated. Page/filter state is retained across language-driven
Activity recreation. Android 13+ uses the platform per-app locale; older versions
load the selected locale asynchronously before recreating with a configuration
context. No global language setting or root configuration is changed.

LanguageRunner additionally exercises the actual picker and Activity recreation,
then restores the previous application locale. This is separate from DesignRunner,
whose per-test configuration does not establish that persistent selection works.
