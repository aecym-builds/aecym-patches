package app.aecym.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    /**
     * Google Photos.
     *
     * Version 8.2.1.1030128190 (versionCode 52721946) is the build the account
     * call sites were reverse engineered from. The experimental target lets the
     * patch be tried on newer builds, where the injected fingerprints may fail
     * loudly instead of silently doing nothing.
     */
    val COMPATIBILITY_GOOGLE_PHOTOS = Compatibility(
        name = "Google Photos",
        packageName = "com.google.android.apps.photos",
        apkFileType = ApkFileType.APK,
        // Google blue, only used as the tile colour in Morphe Manager.
        appIconColor = 0xFF4285F4.toInt(),
        targets = listOf(
            AppTarget(version = "8.2.1.1030128190"),
            AppTarget(version = null, isExperimental = true),
        ),
    )
}
