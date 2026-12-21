package com.example

import android.app.Application
import com.example.installer.DsuInstallService
import com.topjohnwu.superuser.Shell

class DsuNextApp : Application() {

    init {
        // Configure libsu default shell builder cleanly before any Shell.getShell() call
        Shell.enableVerboseLogging = false
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_REDIRECT_STDERR)
                .setTimeout(10)
        )
    }

    override fun onCreate() {
        super.onCreate()
        DsuInstallService.createNotificationChannel(this)
    }
}
