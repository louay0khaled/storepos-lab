package com.louay.storepos.kiosk

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Tablet 1.0 (experimental kiosk): the Device Policy Controller anchor.
 * The system binds this receiver when the app is provisioned as Device
 * Owner (QR provisioning after a factory reset, or
 * `adb shell dpm set-device-owner com.louay.storepos/.kiosk.KioskAdminReceiver`).
 * All policy work lives in [KioskManager]; the receiver itself stays a
 * shell so the component name is stable across versions.
 */
class KioskAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }
}
