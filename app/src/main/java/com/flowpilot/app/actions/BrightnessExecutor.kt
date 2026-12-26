package com.flowpilot.app.actions

import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.flowpilot.app.data.model.ActionType

/**
 * Sets Android system screen brightness (SCREEN_BRIGHTNESS).
 *
 * Requirements:
 * Requires user-grantable WRITE_SETTINGS special access (Settings.System.canWrite(context)).
 */
class BrightnessExecutor(
    private val context: Context,
    private val permissionChecker: (Context) -> Boolean = { ctx ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.System.canWrite(ctx)
        } else {
            true
        }
    },
    private val settingsWriter: (ContentResolver, String, Int) -> Boolean = { cr, name, value ->
        Settings.System.putInt(cr, name, value)
    },
    private val settingsReader: (ContentResolver, String, Int) -> Int = { cr, name, defaultVal ->
        Settings.System.getInt(cr, name, defaultVal)
    },
) : ActionExecutor {

    override val supportedTypes: Set<ActionType> =
        setOf(
            ActionType.SET_SCREEN_BRIGHTNESS,
            ActionType.AUTO_BRIGHTNESS_ON,
            ActionType.AUTO_BRIGHTNESS_OFF,
            ActionType.AUTO_BRIGHTNESS_TOGGLE,
        )

    private fun isAutoBrightnessOn(): Boolean? =
        when (settingsReader(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC -> true
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL -> false
            else -> null
        }

    override fun execute(action: ActionType, parameters: ActionParameters): ActionResult {
        if (action == ActionType.AUTO_BRIGHTNESS_TOGGLE) {
            return toggleState("Auto-brightness", ::isAutoBrightnessOn) { enable ->
                execute(if (enable) ActionType.AUTO_BRIGHTNESS_ON else ActionType.AUTO_BRIGHTNESS_OFF, parameters)
            }
        }
        if (action !in supportedTypes) {
            return ActionResult(false, "Unsupported action for brightness executor", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }

        if (!permissionChecker(context)) {
            return ActionResult(
                false,
                "Screen brightness requires Modify system settings (WRITE_SETTINGS) permission",
                diagnostic = ActionDiagnostic(ActionDiagnosticReason.SETTINGS_PERMISSION_REQUIRED),
            )
        }

        return when (action) {
            ActionType.AUTO_BRIGHTNESS_ON -> {
                try {
                    val alreadyInState = try {
                        settingsReader(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
                    } catch (_: Throwable) {
                        -1
                    } == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    val written = settingsWriter(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
                    )
                    if (!written) {
                        ActionResult(false, "Failed to enable auto-brightness", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED)
                    } else {
                        val readBack = settingsReader(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            -1,
                        )
                        if (readBack == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                            if (alreadyInState) {
                                ActionResult(
                                    true,
                                    "Auto-brightness was already enabled (mode: automatic)",
                                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                                    detail = "expected=1, observed=$readBack",
                                )
                            } else {
                                ActionResult(true, "Auto-brightness enabled (mode: automatic)", detail = "expected=1, observed=$readBack")
                            }
                        } else {
                            ActionResult(true, "Auto-brightness command sent", detail = "expected=1, observed=$readBack")
                        }
                    }
                } catch (e: Exception) {
                    ActionResult(false, "Auto-brightness error", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${e.javaClass.simpleName}")
                }
            }

            ActionType.AUTO_BRIGHTNESS_OFF -> {
                try {
                    val alreadyInState = try {
                        settingsReader(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
                    } catch (_: Throwable) {
                        -1
                    } == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    val written = settingsWriter(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                    )
                    if (!written) {
                        ActionResult(false, "Failed to disable auto-brightness", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED)
                    } else {
                        val readBack = settingsReader(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            -1,
                        )
                        if (readBack == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                            if (alreadyInState) {
                                ActionResult(
                                    true,
                                    "Auto-brightness was already disabled (mode: manual)",
                                    resultCode = ActionResultCode.ALREADY_IN_STATE,
                                    reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                                    detail = "expected=0, observed=$readBack",
                                )
                            } else {
                                ActionResult(true, "Auto-brightness disabled (mode: manual)", detail = "expected=0, observed=$readBack")
                            }
                        } else {
                            ActionResult(true, "Auto-brightness command sent", detail = "expected=0, observed=$readBack")
                        }
                    }
                } catch (e: Exception) {
                    ActionResult(false, "Auto-brightness error", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${e.javaClass.simpleName}")
                }
            }

            ActionType.SET_SCREEN_BRIGHTNESS -> {
                val percent = parameters.screenBrightnessPercent.coerceIn(0, 100)
                val targetBrightness = (percent * 255) / 100

                try {
                    val initialMode = try {
                        settingsReader(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
                    } catch (_: Throwable) {
                        -1
                    }
                    val initialBrightness = try {
                        settingsReader(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                    } catch (_: Throwable) {
                        -1
                    }
                    val alreadyInState = initialMode == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL &&
                        initialBrightness >= 0 && kotlin.math.abs(initialBrightness - targetBrightness) <= 2

                    // Set manual brightness mode (0 = manual, 1 = automatic) so adaptive brightness does not immediately revert
                    settingsWriter(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                    )

                    val written = settingsWriter(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        targetBrightness,
                    )
                    if (!written) {
                        return ActionResult(false, "Failed to write screen brightness setting", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "target=$targetBrightness")
                    }

                    val readBack = settingsReader(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                    // Allow ±2 difference due to rounding/hardware scaling
                    if (readBack >= 0 && kotlin.math.abs(readBack - targetBrightness) <= 2) {
                        if (alreadyInState) {
                            ActionResult(
                                true,
                                "Screen brightness was already $percent% ($readBack/255)",
                                resultCode = ActionResultCode.ALREADY_IN_STATE,
                                reasonCode = com.flowpilot.app.diagnostics.ReasonCode.ALREADY_IN_STATE,
                                detail = "target=$targetBrightness, observed=$readBack",
                            )
                        } else {
                            ActionResult(true, "Screen brightness set to $percent% ($readBack/255)", detail = "target=$targetBrightness, observed=$readBack")
                        }
                    } else {
                        ActionResult(true, "Screen brightness set command sent ($percent%)", detail = "target=$targetBrightness, observed=$readBack")
                    }
                } catch (e: Exception) {
                    ActionResult(false, "Screen brightness error", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.SYSTEM_COMMAND_FAILED, detail = "exception=${e.javaClass.simpleName}")
                }
            }

            else -> ActionResult(false, "Unsupported action for brightness executor", reasonCode = com.flowpilot.app.diagnostics.ReasonCode.UNSUPPORTED_ACTION)
        }
    }
}
