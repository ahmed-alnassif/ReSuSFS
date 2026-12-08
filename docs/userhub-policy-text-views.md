# Policy-text views through UserHub

Import examples/userhub/policy-text-views.sh into UserHub. This example uses existing
SUSFS app-scoped redirects and requires /proc/susfs_open_redirect. It does not add a
kernel mechanism, a ReSuSFS core hook, or a companion application.

Initial configuration is disabled. Configure explicit equal-length ASCII replacements
using the script's commands; existing configured installations retain their rules:

```sh
SCRIPT=/data/adb/ReSuSFS/scripts/ReSuSFS_policy-text-views.sh
sh "$SCRIPT" add lineage stockos
sh "$SCRIPT" add aospa aosp_
sh "$SCRIPT" enable
sh "$SCRIPT" status
```

The imported filename may differ; use its actual UserHub path. Enable its
boot-completed toggle to restore the views after reboot. UserHub's Run button invokes
it without arguments: that reapplies saved configuration and prints runtime status.
The provider must already be loaded. A custom delayed-provider coordinator should
invoke ReSuSFS's existing --run-bootcompleted-scripts after loading; no script-specific
core call or background polling is needed.

Configuration stays in /data/adb/ReSuSFS/policy_text. Public labeled copies stay in
/data/local/tmp/resusfs-policy-text. Only these three files are covered:
/vendor/etc/selinux/vendor_sepolicy.cil,
/system_ext/etc/selinux/system_ext_sepolicy.cil,
/vendor/etc/selinux/vendor_file_contexts.
Original files and the enforced SELinux policy are unchanged. Scheme-3 redirects apply
only to eligible unmounted app processes. Other modules' redirect ownership is checked;
this script refuses a collision and removes only its own destinations.

To stop it now, run `sh "$SCRIPT" disable`. Also switch off its UserHub boot toggle
before removing the script. Switching off only the boot toggle does not undo rules
already registered in the current kernel. Kernel writes are not a multi-file atomic
transaction; status distinguishes saved rules from the last fully applied rules and
shows how many files are registered. A failed operation can leave configuration
pending. A killed writer's /dev lock resets on reboot.

Tests: python3 tools/test_policy_text.py and
TEST_SHELL='busybox sh' python3 tools/test_policy_text.py.
Fourteen host cases cover configuration validation, literal transformation, ownership,
missing files, symlinks, saved/applied reporting and UserHub's no-argument invocation.
On the development zeus phone, execution through the existing UserHub dispatcher
registered all three views and K PLUS reached its home screen. A new reboot remains
unverified; no banking credentials or transactions are entered during validation.

The native companion proposal is preserved separately on the contributor's
companion/native-preview branch. It is not part of this script contribution. An
optional adapter on the test phone forwards the existing preview controls to this
single script implementation; the core module does not depend on that adapter.
