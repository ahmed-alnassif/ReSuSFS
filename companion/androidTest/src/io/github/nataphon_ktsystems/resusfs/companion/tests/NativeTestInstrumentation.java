// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.WindowManager;

/** Test-only readiness guard; never changes authentication, timeout or global power settings. */
public class NativeTestInstrumentation extends Instrumentation {
    @Override public Activity startActivitySync(Intent intent){
        PowerManager power=getTargetContext().getSystemService(PowerManager.class);
        KeyguardManager keyguard=getTargetContext().getSystemService(KeyguardManager.class);
        if(!power.isInteractive()||keyguard.isKeyguardLocked())throw new IllegalStateException("Wake and unlock the phone normally before interactive native validation");
        return super.startActivitySync(intent);
    }
    @Override public void callActivityOnCreate(Activity activity,Bundle state){
        super.callActivityOnCreate(activity,state);
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
}
