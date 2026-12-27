package dev.xvsu.hutwatch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ModuleUpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) context.grantHostAccess()
    }
}
