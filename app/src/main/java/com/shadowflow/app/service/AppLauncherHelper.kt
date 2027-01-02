package com.shadowflow.app.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object AppLauncherHelper {

    private val APP_ALIASES = mapOf(
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "whatapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "whats app" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "what's app" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "wa" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "whatsapp business" to listOf("com.whatsapp.w4b", "com.whatsapp"),
        "chrome" to listOf("com.android.chrome"),
        "gmail" to listOf("com.google.android.gm"),
        "youtube" to listOf("com.google.android.youtube"),
        "telegram" to listOf("org.telegram.messenger", "org.thunderdog.challegram"),
        "instagram" to listOf("com.instagram.android"),
        "messages" to listOf("com.google.android.apps.messaging", "com.samsung.android.messaging"),
        "notes" to listOf("com.google.android.keep", "com.samsung.android.app.notes"),
        "keep" to listOf("com.google.android.keep"),
        "slack" to listOf("com.Slack"),
        "discord" to listOf("com.discord"),
        "settings" to listOf("com.android.settings")
    )

    fun launchApp(context: Context, query: String): String? {
        val clean = query.trim().lowercase()
            .replace("व्हाट्सएप", "whatsapp")
            .replace("व्हाट्सऐप", "whatsapp")
            .replace("क्रोम", "chrome")
            .replace("यूट्यूब", "youtube")
            .replace("जीमेल", "gmail")
            .replace("टेलीग्राम", "telegram")
            .replace("इंस्टाग्राम", "instagram")
            .replace("सेटिंग्स", "settings")
        if (clean.isEmpty()) return null
        val pm = context.packageManager

        // 1. Check fast known aliases first
        val aliasPackages = APP_ALIASES[clean]
            ?: APP_ALIASES.entries.firstOrNull { clean.contains(it.key) }?.value

        if (aliasPackages != null) {
            for (pkg in aliasPackages) {
                val intent = pm.getLaunchIntentForPackage(pkg)
                if (intent != null && safeStartActivity(context, intent)) {
                    return resolveDisplayName(pm, pkg, clean)
                }
            }
        }

        // 2. Scan all launcher activities dynamically so ANY installed app opens
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val bestMatch = activities.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            label == clean || label.contains(clean) || clean.contains(label)
        }

        if (bestMatch != null) {
            val pkg = bestMatch.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null && safeStartActivity(context, launch)) {
                return bestMatch.loadLabel(pm).toString()
            }
        }

        return null
    }

    private fun safeStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveDisplayName(pm: PackageManager, pkg: String, fallback: String): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            fallback.replaceFirstChar { it.uppercase() }
        }
    }
}
