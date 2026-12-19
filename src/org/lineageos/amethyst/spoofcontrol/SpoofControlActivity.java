/* Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.amethyst.spoofcontrol;

import android.os.Bundle;
import android.view.MenuItem;
import android.widget.FrameLayout;

import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;

public class SpoofControlActivity extends CollapsingToolbarBaseActivity {
    private int mFragmentContainerId;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout container = new FrameLayout(this);
        mFragmentContainerId = R.id.spoof_control_fragment_container;
        container.setId(mFragmentContainerId);
        setContentView(container);
        if (state == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(mFragmentContainerId, new SpoofControlFragment())
                    .commit();
        }
        if (getActionBar() != null) {
            getActionBar().setDisplayHomeAsUpEnabled(true);
        }
    }
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
