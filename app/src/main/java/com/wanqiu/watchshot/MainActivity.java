package com.wanqiu.watchshot;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ShotAccessibilityService.captureNow(this);
        finish();
    }
}
