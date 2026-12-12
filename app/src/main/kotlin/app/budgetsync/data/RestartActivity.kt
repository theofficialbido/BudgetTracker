package app.budgetsync.data

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Process
import app.budgetsync.MainActivity

/**
 * An invisible screen in a process of its own (`:restart` in the manifest) that opens the app again after Import from old
 * version. It makes sure the app's own process has ended, so nothing still holds the old database, then opens
 * [MainActivity] in a fresh process and ends its own.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(EXTRA_PID, 0)
        if (pid > 0 && pid != Process.myPid()) Process.killProcess(pid)
        startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        const val EXTRA_PID = "pid"
    }
}
