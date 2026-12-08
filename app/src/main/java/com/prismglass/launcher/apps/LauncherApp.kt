package com.prismglass.launcher.apps

import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.os.UserHandle

data class LauncherApp(val component: ComponentName, val user: UserHandle, val label: String,
    val category: Int = ApplicationInfo.CATEGORY_UNDEFINED) {
    val key: String get() = "${user.hashCode()}:${component.flattenToString()}"
    /** True for apps from an Android work profile. */
    val isWork: Boolean get() = user != android.os.Process.myUserHandle()
}

