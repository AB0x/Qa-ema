package com.ab0x.qaema.device

import android.Manifest.permission.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

fun Context.has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

object Access {
    /** Before Android 12, looking for Bluetooth devices counted as using location. */
    val radio = if (Build.VERSION.SDK_INT >= 31) listOf(BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE, BLUETOOTH_CONNECT) else listOf(ACCESS_FINE_LOCATION)
    val tell = if (Build.VERSION.SDK_INT >= 33) listOf(POST_NOTIFICATIONS) else emptyList()
    fun missing(c: Context) = (radio + tell).filter { !c.has(it) }
    fun radioOk(c: Context) = radio.all { c.has(it) }
}
