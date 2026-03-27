package com.op.offlinechat;

 import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class WifiDirectBroadcastReceiver extends BroadcastReceiver {
    private static final String TAG = "WifiDirectReceiver";

    public WifiDirectBroadcastReceiver() {
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        // WiFi Direct is no longer used in the current version of the app.
        // The app now uses Bluetooth Low Energy (BLE) for mesh networking.
    }
}
