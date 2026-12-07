# ReSuSFS Companion (contributor preview)

Native Android client proposed for ReSuSFS. It uses the repository's own icon and
Material You palette; it is not labelled as an approved official release. See
[ownership and branding](../docs/companion-ownership.md).

The client has Overview, Protection and Diagnostics screens. ReSuSFS's module owns
policy-text settings and restores them at its late stage. SELinux type editing is
forwarded to the installed LKM provider, which continues to own and restore that list.
There is no WebView, network permission, background service, automatic root grant,
app-profile editing or second module installer. The WebUI remains a fallback.

## Build

Java 17+, Android SDK platform 34/build-tools 36.0.0, native-host aapt2, zipalign and
apksigner on PATH:

```sh
./companion/build.sh
```

Output: companion/dist/resusfs-companion-debug.apk. A development key stays in ignored
.build/. No signing key or APK is committed. The development application ID is
io.github.nataphon_ktsystems.resusfs.companion, not a claimed SUSFS-owned domain.

## Policy-text controls

Off by default. Up to 32 explicit equal-length ASCII-identifier replacements are
applied to three public files only:

- /vendor/etc/selinux/vendor_sepolicy.cil
- /system_ext/etc/selinux/system_ext_sepolicy.cil
- /vendor/etc/selinux/vendor_file_contexts

Original files and the enforced SELinux policy are unchanged. Public, labeled copies
live in /data/local/tmp/resusfs-policy-text; root-only configuration lives under
/data/adb/ReSuSFS/policy_text. Scheme-3 redirects apply to eligible unmounted apps.
The initial backend requires the provider's /proc/susfs_open_redirect control node;
other providers are reported unsupported rather than silently changing scope.

```sh
sh /data/adb/modules/ReSuSFS/policy_text.sh add lineage stockos
sh /data/adb/modules/ReSuSFS/policy_text.sh add aospa aosp_
sh /data/adb/modules/ReSuSFS/policy_text.sh enable
sh /data/adb/modules/ReSuSFS/policy_text.sh status
# Rollback only this feature's redirects; retain unrelated settings.
sh /data/adb/modules/ReSuSFS/policy_text.sh disable
```

No replacements or bank profiles are enabled automatically. Other modules' redirect
ownership is checked before applying, and only this backend's destinations are removed
on disable/uninstall. Kernel writes are not an atomic multi-file transaction; status
reports registered files and saved/applied divergence. A failed operation can leave
settings pending. A killed configuration writer can require a reboot to release its
/dev lock. The companion need not run for restoration at boot.

## Checks

```sh
python3 tools/test_policy_text.py
TEST_SHELL='busybox sh' python3 tools/test_policy_text.py
python3 tools/test_companion_api.py
./companion/build.sh
```

Host tests cover validation, ownership, literal copies, missing sources, symlinks,
read-only queries and provider delegation. Kernel acceptance, native navigation/root
approval/accessibility and a fresh reboot must be checked separately. Successful
module checks are not a guarantee that any banking app accepts a device.

## Device validation of this proposal

The backend has been migrated onto Android 16 zeus: saved rules matched the three
registered ReSuSFS-owned views, the native late-stage apply path succeeded, and LKM
context hooks remained armed. With the branded preview installed and the old prototype
removed, K PLUS reached its home activity and Paotang reached its normal PIN activity.
The branded APK reported a successful warm launch. This is not a newly completed
bank login or a reboot test; native root-control interaction and accessibility remain
unverified. The phone-specific kernel compatibility coordinator was preserved and is
not shipped by this proposal.
