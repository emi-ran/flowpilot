package com.flowpilot.app.actions

import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.content.pm.ServiceInfo
import com.flowpilot.app.data.model.ActionType
import com.flowpilot.app.diagnostics.ReasonCode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TermuxAccessTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val packages get() = shadowOf(app.packageManager)
    private val otherPackage = "com.example.permissionowner"

    @After
    fun removeTestPackages() {
        packages.removePackage(TermuxAccess.PACKAGE)
        packages.removePackage(otherPackage)
    }

    @Test
    fun reportsTermuxNotInstalled() {
        assertThat(TermuxAccess.status(app)).isEqualTo(TermuxAccess.Status.NOT_INSTALLED)
    }

    @Test
    fun requiresTermuxToDeclareThePermissionAndExportTheService() {
        installTermux(hasPermission = false)
        assertThat(TermuxAccess.status(app)).isEqualTo(TermuxAccess.Status.UNSUPPORTED)

        packages.installPackage(PackageInfo().apply {
            packageName = otherPackage
            permissions = arrayOf(commandPermission(otherPackage))
        })
        assertThat(TermuxAccess.status(app)).isEqualTo(TermuxAccess.Status.UNSUPPORTED)
        packages.removePackage(otherPackage)

        installTermux(hasService = false)
        assertThat(TermuxAccess.status(app)).isEqualTo(TermuxAccess.Status.UNSUPPORTED)

        installTermux(exported = false)
        assertThat(TermuxAccess.status(app)).isEqualTo(TermuxAccess.Status.UNSUPPORTED)
    }

    @Test
    fun distinguishesMissingGrantFromReady() {
        installTermux()

        val context = object : ContextWrapper(app) {
            var granted = false
            override fun checkSelfPermission(permission: String): Int =
                if (permission != TermuxAccess.PERMISSION) super.checkSelfPermission(permission)
                else if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        }
        assertThat(TermuxAccess.status(context)).isEqualTo(TermuxAccess.Status.PERMISSION_MISSING)
        context.granted = true
        assertThat(TermuxAccess.status(context)).isEqualTo(TermuxAccess.Status.READY)
    }

    @Test
    fun executorReportsAnUnsupportedInstallationBeforeDispatch() = runBlocking {
        installTermux(hasPermission = false, hasService = false)
        val executor = TermuxExecutor(app) { TermuxPreferences(enabled = true) }
        val result = executor.executeAsync(ActionType.RUN_TERMUX_COMMAND, ActionParameters())
        assertThat(result.reasonCode).isEqualTo(ReasonCode.TERMUX_UNSUPPORTED)
    }

    private fun installTermux(
        hasPermission: Boolean = true,
        hasService: Boolean = true,
        exported: Boolean = true,
    ) {
        packages.removePackage(TermuxAccess.PACKAGE)
        packages.installPackage(PackageInfo().apply {
            packageName = TermuxAccess.PACKAGE
            applicationInfo = ApplicationInfo().apply { enabled = true }
            if (hasPermission) permissions = arrayOf(commandPermission(TermuxAccess.PACKAGE))
            if (hasService) services = arrayOf(ServiceInfo().apply {
                name = "com.termux.app.RunCommandService"
                enabled = true
                this.exported = exported
            })
        })
    }

    private fun commandPermission(owner: String) = PermissionInfo().apply {
        name = TermuxAccess.PERMISSION
        packageName = owner
        protectionLevel = PermissionInfo.PROTECTION_DANGEROUS
    }
}
