package com.aroharetreat.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Keep the switchable alias out of the live task so disabling it won't close settings. */
public final class LauncherActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
