package com.daffa.jarvis

import android.content.Context
import android.content.Intent

data class LaunchableApp(
    val label: String,
    val packageName: String
)

object AppCatalog {
    fun load(context: Context): List<LaunchableApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        // Do not use MATCH_DEFAULT_ONLY here. Launcher activities commonly
        // declare MAIN + LAUNCHER without CATEGORY_DEFAULT, so that flag
        // can hide otherwise normal installed apps from the catalog.
        val activities = context.packageManager.queryIntentActivities(intent, 0)

        return activities
            .mapNotNull { info ->
                val activityInfo = info.activityInfo ?: return@mapNotNull null
                val packageName = activityInfo.packageName
                context.packageManager.getLaunchIntentForPackage(packageName)
                    ?: return@mapNotNull null

                LaunchableApp(
                    label = info.loadLabel(context.packageManager).toString(),
                    packageName = packageName
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
}
