# Native companion: ownership and branding

This is a proposed contributor preview, not an approved official application.

## Ownership

- SUSFS kernel/provider owns hiding primitives, hook coverage and context-type settings.
- The LKM loader restores its own saved SELinux type list after normal or late loading.
- ReSuSFS owns policy-text replacement rules, generated copies, redirect ownership,
  status and restoration in its late stage. The backend is off by default.
- The native client requests normal root approval and calls ReSuSFS's narrow shell API.
  Context editing delegates to the LKM provider; it does not create a second type list.
- Neither APK installation nor a running activity is needed for boot restoration.

The phone-specific exact-Requiem loader is deliberately outside this contribution.
ReSuSFS must run its late stage after the provider is ready; a provider loaded after
boot completion requires its coordinator to invoke that existing stage again.

## Brand sources

- Name: ReSuSFS, as used in README.md and module/module.prop.
- Launcher/header icon: byte-for-byte copy of assets/icon.png, also used by the WebUI.
- Colours: Material You, with fallback values from webui/utils/theme.css; both light
  and dark appearances are supported. No new project logo is invented.
- Development package: io.github.nataphon_ktsystems.resusfs.companion, derived from the
  contributor's GitHub identity. This does not claim ownership of a susfs domain or
  a maintainer-approved permanent application ID.
- Launcher label: ReSuSFS Companion (Preview). Maintainer approval of the app name,
  icon usage, package and release signing identity is still required before release.

Keep useful checks, provider state and root-approval errors. The companion avoids the
second module updater and repeated status panels. The existing WebUI is retained as
fallback during review; no unrelated UserHub functionality is removed.

## Migration and validation

Move only the policy-text configuration and its three owned redirects from the prior
LKM prototype. Preserve the driver context list, profiles, loader compatibility,
ReSuSFS's existing settings and all unrelated redirects. Keep old script/config/APK
backups and a rollback path until fresh app launches and a reboot are verified.

A configured file count is not evidence of bank compatibility: show enabled state,
registered files and whether saved rules match the last fully applied configuration.
UI/root-approval testing and reboot verification are separate from host tests.
