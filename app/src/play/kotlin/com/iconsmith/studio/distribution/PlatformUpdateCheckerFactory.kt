package com.iconsmith.studio.distribution

object PlatformUpdateCheckerFactory {
    fun create(): AppUpdateChecker = NoOpUpdateChecker
}

private object NoOpUpdateChecker : AppUpdateChecker {
    override fun checkForUpdate(currentVersionName: String): AppUpdateInfo? = null
}
