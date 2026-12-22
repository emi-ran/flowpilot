package com.flowpilot.app.quicksettings

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.flowpilot.app.R
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.engine.ManualRuleRunner
import com.flowpilot.app.ui.util.localizedForAppLanguage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Invisible runner behind a rule tile: one tap runs the rule, with no dialog. It is an activity so
 * the system unlocks the device and closes the shade first (a screenshot must not capture either).
 * Not exported, because it runs without asking.
 */
class RuleTileRunActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        val ruleId = intent?.getStringExtra(EXTRA_RULE_ID)
        // A recreated activity must not run the rule a second time.
        if (ruleId == null || savedInstanceState != null) {
            finish()
            return
        }
        lifecycleScope.launch {
            val repository = AutomationRepository(applicationContext)
            val language = repository.appLanguage.first()
            val strings = applicationContext.localizedForAppLanguage(language)
            val rule = repository.automations.first().firstOrNull { it.id == ruleId }
            val message = when {
                rule == null -> strings.getString(R.string.shortcut_missing)
                !rule.enabled -> strings.getString(R.string.shortcut_disabled_desc)
                else -> {
                    delay(SHADE_CLOSE_MILLIS)
                    val result = ManualRuleRunner(applicationContext, repository).runSavedShortcut(rule, language)
                    if (result.failureCount == 0) {
                        strings.getString(R.string.test_run_executed_success, result.successCount)
                    } else {
                        strings.getString(
                            R.string.test_run_executed_errors,
                            result.successCount,
                            result.failureCount,
                            result.failureMessages.joinToString(", "),
                        )
                    }
                }
            }
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
        private const val SHADE_CLOSE_MILLIS = 600L
    }
}
