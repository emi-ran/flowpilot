package com.flowpilot.app.quicksettings

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.flowpilot.app.R
import com.flowpilot.app.data.AutomationRepository
import com.flowpilot.app.ui.util.localizedForAppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * One Quick Settings button bound to a saved rule. A tap runs it straight away through
 * [RuleTileRunActivity]; a locked device must unlock first.
 */
abstract class RuleTileService(private val slot: Int) : TileService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var listening: Job? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        val repository = AutomationRepository(applicationContext)
        listening = serviceScope.launch {
            combine(repository.automations, repository.appLanguage) { rules, language ->
                val tile = qsTile ?: return@combine
                val strings = applicationContext.localizedForAppLanguage(language)
                val ruleId = RuleTileSlots.ruleId(applicationContext, slot)
                val rule = rules.firstOrNull { it.id == ruleId }
                tile.state = if (rule == null) Tile.STATE_UNAVAILABLE else Tile.STATE_INACTIVE
                tile.label = rule?.normalizedName ?: strings.getString(R.string.app_name)
                tile.icon = RuleTileIcons.platformIcon(RuleTileSlots.icon(applicationContext, slot))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = rule?.let {
                        strings.getString(if (it.enabled) R.string.rule_tile_run else R.string.rule_tile_disabled)
                    }
                }
                tile.updateTile()
            }.collect {}
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val ruleId = RuleTileSlots.ruleId(applicationContext, slot) ?: return
        // SystemUI asks for the unlock itself and then launches. Going through unlockAndRun
        // first loses the callback on some devices, so nothing opens after unlocking.
        open(ruleId)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open(ruleId: String) {
        val intent = Intent(this, RuleTileRunActivity::class.java)
            // Distinct data keeps a reassigned tile from reusing the previous rule's intent.
            .setData(Uri.parse("flowpilot://tile/$slot/${Uri.encode(ruleId)}"))
            .putExtra(RuleTileRunActivity.EXTRA_RULE_ID, ruleId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, slot, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

class RuleTile1 : RuleTileService(0)
class RuleTile2 : RuleTileService(1)
class RuleTile3 : RuleTileService(2)
class RuleTile4 : RuleTileService(3)
class RuleTile5 : RuleTileService(4)
class RuleTile6 : RuleTileService(5)
class RuleTile7 : RuleTileService(6)
class RuleTile8 : RuleTileService(7)
class RuleTile9 : RuleTileService(8)
class RuleTile10 : RuleTileService(9)
