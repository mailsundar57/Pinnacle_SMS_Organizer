package com.pinnacle.smsorganizer.diagnostics

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Telephony

data class SmsHandlerDiagnostics(
    val isDefaultSmsApp: Boolean,
    val roleAvailable: Boolean,
    val targetSdk: Int,
    val androidVersion: String,
    val telephonyAvailable: Boolean,
    val installationSource: String,
    val manifestChecks: List<Pair<String, Boolean>>,
    val runtimePermissions: List<Pair<String, Boolean>>
) {
    val missingManifestRequirements: List<String>
        get() = manifestChecks.filterNot { it.second }.map { it.first }

    fun toDisplayText(): String = buildString {
        appendLine("Default SMS role: ${if (isDefaultSmsApp) "Granted" else "Not granted"}")
        appendLine("SMS role available: ${if (roleAvailable) "Yes" else "No"}")
        appendLine("Target SDK: $targetSdk")
        appendLine("Android version: $androidVersion")
        appendLine("Telephony feature: ${if (telephonyAvailable) "Available" else "Unavailable"}")
        appendLine("Installation source: $installationSource")
        appendLine()
        appendLine("Manifest requirements:")
        manifestChecks.forEach { (name, passed) ->
            appendLine("${if (passed) "PASS" else "MISSING"} — $name")
        }
        appendLine()
        appendLine("Runtime permission grants:")
        runtimePermissions.forEach { (name, granted) ->
            appendLine("${if (granted) "Granted" else "Not granted"} — $name")
        }
        appendLine()
        append("No SMS content, addresses, or message identifiers are included in this report.")
    }

    companion object {
        private val schemes = listOf("sms", "smsto", "mms", "mmsto")

        fun inspect(context: Context): SmsHandlerDiagnostics {
            val packageManager = context.packageManager
            val packageName = context.packageName
            val installationSource = installationSource(packageManager, packageName)
            val packageInfo = packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_PERMISSIONS or PackageManager.GET_RECEIVERS or
                    PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES
            )
            val permissions = packageInfo.requestedPermissions.orEmpty().toSet()
            val receivers = packageInfo.receivers.orEmpty()
            val services = packageInfo.services.orEmpty()

            fun hasPermission(permission: String) = permission in permissions

            fun resolvesActivity(action: String, scheme: String): Boolean {
                val intent = Intent(action).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    data = Uri.parse("$scheme:")
                    setPackage(packageName)
                }
                return packageManager.queryIntentActivities(
                    intent, PackageManager.MATCH_DEFAULT_ONLY
                ).any { it.activityInfo?.packageName == packageName }
            }

            fun resolvesService(action: String, scheme: String): Boolean {
                val intent = Intent(action).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    data = Uri.parse("$scheme:")
                    setPackage(packageName)
                }
                return packageManager.queryIntentServices(
                    intent, PackageManager.MATCH_DEFAULT_ONLY
                ).any { it.serviceInfo?.packageName == packageName }
            }

            fun receiverPermission(
                action: String,
                requiredPermission: String,
                mimeType: String? = null
            ): Boolean {
                val resolved = Intent(action).apply {
                    setPackage(packageName)
                    if (mimeType != null) type = mimeType
                }
                return packageManager.queryBroadcastReceivers(
                    resolved, 0
                ).any { match ->
                    val componentName = match.activityInfo?.name
                    match.activityInfo?.packageName == packageName &&
                        receivers.any {
                            it.name == componentName && it.permission == requiredPermission && it.exported
                        }
                }
            }

            val composeRoutes = schemes.map { scheme ->
                "ACTION_SENDTO ($scheme:)" to resolvesActivity(Intent.ACTION_SENDTO, scheme)
            }
            val respondRoutes = schemes.map { scheme ->
                "RESPOND_VIA_MESSAGE ($scheme:)" to resolvesService(
                    TelephonyManagerActions.RESPOND_VIA_MESSAGE, scheme
                )
            }
            val sendServicePermission = services.any {
                it.permission == android.Manifest.permission.SEND_RESPOND_VIA_MESSAGE && it.exported
            }
            val requiredSmsRoleWapPushRoute = receiverPermission(
                Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION,
                android.Manifest.permission.BROADCAST_WAP_PUSH,
                "application/vnd.wap.mms-message"
            )

            val manifestChecks = buildList {
                addAll(composeRoutes)
                val smsReceiverFound = receiverPermission(
                    Telephony.Sms.Intents.SMS_DELIVER_ACTION,
                    android.Manifest.permission.BROADCAST_SMS
                )
                add("SMS_DELIVER receiver exported with BROADCAST_SMS" to smsReceiverFound)
                add("RECEIVE_SMS declared" to hasPermission(android.Manifest.permission.RECEIVE_SMS))
                add("READ_SMS declared" to hasPermission(android.Manifest.permission.READ_SMS))
                add("SEND_SMS declared" to hasPermission(android.Manifest.permission.SEND_SMS))
                add("SMS-role WAP_PUSH_DELIVER eligibility route" to requiredSmsRoleWapPushRoute)
                addAll(respondRoutes)
                add("RESPOND_VIA_MESSAGE service exported with SEND_RESPOND_VIA_MESSAGE" to sendServicePermission)
            }

            val roleManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.getSystemService(RoleManager::class.java)
            } else null
            val defaultPackage = Telephony.Sms.getDefaultSmsPackage(context)
            val isDefault = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                roleManager?.isRoleHeld(RoleManager.ROLE_SMS) == true && defaultPackage == packageName
            } else defaultPackage == packageName
            val roleAvailable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                roleManager?.isRoleAvailable(RoleManager.ROLE_SMS) == true
            } else true

            val runtimePermissions = listOf(
                android.Manifest.permission.READ_SMS,
                android.Manifest.permission.RECEIVE_SMS,
                android.Manifest.permission.SEND_SMS
            ).map { permission ->
                permission.substringAfterLast('.') to
                    (packageManager.checkPermission(permission, packageName) == PackageManager.PERMISSION_GRANTED)
            }

            return SmsHandlerDiagnostics(
                isDefaultSmsApp = isDefault,
                roleAvailable = roleAvailable,
                targetSdk = context.applicationInfo.targetSdkVersion,
                androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                telephonyAvailable = packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
                installationSource = installationSource,
                manifestChecks = manifestChecks,
                runtimePermissions = runtimePermissions
            )
        }

        @Suppress("DEPRECATION")
        private fun installationSource(packageManager: PackageManager, packageName: String): String =
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    when (packageManager.getInstallSourceInfo(packageName).packageSource) {
                        PackageInstaller.PACKAGE_SOURCE_STORE -> "App store"
                        PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE -> "Local APK file"
                        PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE -> "Downloaded APK file"
                        PackageInstaller.PACKAGE_SOURCE_OTHER -> "Other installer source"
                        else -> "Unspecified installer source"
                    }
                } else {
                    val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        packageManager.getInstallSourceInfo(packageName).installingPackageName
                    } else {
                        packageManager.getInstallerPackageName(packageName)
                    }
                    installer ?: "Unknown installer source"
                }
            } catch (_: PackageManager.NameNotFoundException) {
                "Unavailable"
            }
    }
}

private object TelephonyManagerActions {
    const val RESPOND_VIA_MESSAGE = "android.intent.action.RESPOND_VIA_MESSAGE"
}
