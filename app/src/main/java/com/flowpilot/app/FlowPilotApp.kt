package com.flowpilot.app

import android.app.Application
import android.util.Log
import com.flowpilot.app.actions.ShizukuShell
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.ui.util.applyAppLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FlowPilotApp : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ShizukuShell.instance.init(this)
        val initialLanguage = try {
            AutomationRepository.getPersistedLanguage(this)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read persisted language: ${e.javaClass.simpleName}")
            "system"
        }
        applyAppLocale(this, initialLanguage)
        applicationScope.launch {
            val repository = AutomationRepository(this@FlowPilotApp)
            try {
                repository.migrateLegacySecretsIfNeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Legacy secret migration failed: ${e.javaClass.simpleName}")
            }
            try {
                repository.syncPersistedLanguage()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Language sync failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private companion object {
        const val TAG = "FlowPilotApp"
    }
}
