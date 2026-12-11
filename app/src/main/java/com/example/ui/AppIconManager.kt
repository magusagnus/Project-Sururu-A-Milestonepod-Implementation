package com.example.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

object AppIconManager {
    const val ICON_ADAPTIVE = "adaptativo"
    const val ICON_CLASSIC = "classico"

    const val ALIAS_ADAPTIVE = "com.example.MainActivityAdaptive"
    const val ALIAS_CLASSIC = "com.example.MainActivityClassic"

    fun normalize(raw: String?): String = when (raw?.trim()?.lowercase()) {
        ICON_CLASSIC, "classic" -> ICON_CLASSIC
        else -> ICON_ADAPTIVE
    }

    fun apply(context: Context, mode: String): Boolean {
        val norm = normalize(mode)
        val pm = context.packageManager
        val pkg = context.packageName
        val adaptiveComp = ComponentName(pkg, ALIAS_ADAPTIVE)
        val classicComp = ComponentName(pkg, ALIAS_CLASSIC)

        val wantAdaptive = norm == ICON_ADAPTIVE
        val adaptiveState = pm.getComponentEnabledSetting(adaptiveComp)
        val classicState = pm.getComponentEnabledSetting(classicComp)

        val isAdaptiveActive = adaptiveState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            adaptiveState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val isClassicActive = classicState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        if (wantAdaptive && isAdaptiveActive && !isClassicActive) return false
        if (!wantAdaptive && isClassicActive && !isAdaptiveActive) return false

        val enableComp = if (wantAdaptive) adaptiveComp else classicComp
        val disableComp = if (wantAdaptive) classicComp else adaptiveComp

        // Enable the newly chosen launcher alias before disabling the previous one.
        pm.setComponentEnabledSetting(
            enableComp,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            disableComp,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
        return true
    }
}
