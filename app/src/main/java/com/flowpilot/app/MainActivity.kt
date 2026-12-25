package com.flowpilot.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import com.flowpilot.app.places.MapsLinks
import com.flowpilot.app.ui.components.LocalSharedMap
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.content.Intent
import android.os.Bundle
import android.content.pm.PackageManager
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.flowpilot.app.actions.ShizukuPermissionBridge
import com.flowpilot.app.actions.ShizukuShell
import com.flowpilot.app.engine.NfcTagHandoff
import com.flowpilot.app.engine.NfcBackgroundConfirmationGate
import com.flowpilot.app.engine.NfcIntentSession
import com.flowpilot.app.ui.FlowPilotRoot
import com.flowpilot.app.ui.theme.FlowPilotTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import rikka.shizuku.Shizuku
import androidx.compose.runtime.LaunchedEffect
import com.flowpilot.app.data.model.hasTrigger
import com.flowpilot.app.data.model.TriggerEvent

class MainActivity : ComponentActivity() {

    private val sharedMap = mutableStateOf<String?>(null)
    private var nfcAdapter: NfcAdapter? = null
    private val nfcIntentSession = NfcIntentSession()
    private var nfcReaderDemand = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Shizuku.addRequestPermissionResultListener(requestListener)
        initNfcReaderMode()
        handleNfcDiscoveryIntent(intent)
        if (savedInstanceState == null) receiveMap(intent)
        setContent {
            val vm: com.flowpilot.app.ui.AppViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            val appLanguage by vm.appLanguage.collectAsState()
            val appTheme by vm.appTheme.collectAsState()
            val hasPendingNfcConfirmation by NfcBackgroundConfirmationGate.hasPendingConfirmation.collectAsState()
            val rules by vm.automations.collectAsState()
            val captureRequested by NfcTagHandoff.captureRequested.collectAsState()
            val engineEnabled by vm.engineEnabled.collectAsState()
            val needsReader = captureRequested || (engineEnabled && rules.any { it.rule.enabled && it.rule.hasTrigger(TriggerEvent.NFC_TAG_SCANNED) })
            LaunchedEffect(needsReader) {
                nfcReaderDemand = needsReader
                if (needsReader && nfcIntentSession.readerModeAllowed && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) enableNfcReaderMode()
                else disableNfcReaderMode()
            }

            val isDark = when (appTheme.lowercase()) {
                "light" -> false
                "dark" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }

            com.flowpilot.app.ui.util.AppLocaleProvider(appLanguage) {
                FlowPilotTheme(darkTheme = isDark) {
                    com.flowpilot.app.ui.components.SystemBarIcons(window)
                    CompositionLocalProvider(LocalSharedMap provides sharedMap) {
                        FlowPilotRoot(vm)
                    }
                    if (hasPendingNfcConfirmation) {
                        AlertDialog(
                            onDismissRequest = NfcBackgroundConfirmationGate::dismiss,
                            title = { Text(stringResource(R.string.nfc_background_confirm_title)) },
                            text = { Text(stringResource(R.string.nfc_background_confirm_desc)) },
                            confirmButton = {
                                TextButton(onClick = { NfcBackgroundConfirmationGate.confirm() }) {
                                    Text(stringResource(R.string.nfc_background_confirm_action))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = NfcBackgroundConfirmationGate::dismiss) {
                                    Text(stringResource(R.string.btn_cancel))
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (nfcReaderDemand && nfcIntentSession.readerModeAllowed) enableNfcReaderMode()
    }

    override fun onPause() {
        disableNfcReaderMode()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveMap(intent)
        handleNfcDiscoveryIntent(intent)
    }

    // A share only stages a link. No lookup, rule edit or automation runs on receipt.
    private fun receiveMap(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val text = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
        val link = MapsLinks.sharedLink(text.orEmpty())
        sharedMap.value = link
        Toast.makeText(this, if (link == null) R.string.place_invalid else R.string.place_received, Toast.LENGTH_LONG).show()
    }

    private fun handleNfcDiscoveryIntent(intent: Intent?) {
        // Manifest NFC intents are caller-spoofable. They only open this user-confirmed gate.
        if (NfcBackgroundConfirmationGate.requestConfirmation(intent)) {
            nfcIntentSession.markIntentOriginated()
            disableNfcReaderMode()
        }
    }

    private fun initNfcReaderMode() {
        val manager = getSystemService(android.nfc.NfcManager::class.java)
        nfcAdapter = manager?.defaultAdapter ?: NfcAdapter.getDefaultAdapter(this)
    }

    private fun enableNfcReaderMode() {
        val adapter = nfcAdapter ?: return
        if (adapter.isEnabled) {
            try {
                adapter.enableReaderMode(this, nfcReaderCallback, NFC_READER_FLAGS, null)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "NFC reader mode unavailable while activity is not resumed", e)
            }
        }
    }

    private fun disableNfcReaderMode() {
        val adapter = nfcAdapter ?: return
        try {
            adapter.disableReaderMode(this)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "NFC reader mode already disabled", e)
        }
    }

    private val nfcReaderCallback = NfcAdapter.ReaderCallback { tag: Tag ->
        // ReaderMode invokes this only for a tag discovered by Android's NFC stack. Intent extras are forgeable.
        if (nfcIntentSession.emitReaderModeTag(tag.id, NfcTagHandoff::emitTagScanned)) {
            runOnUiThread {
                Toast.makeText(this, getString(R.string.nfc_tag_scanned_toast), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val requestListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == ShizukuShell.REQUEST_PERMISSION_CODE) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            Toast.makeText(
                this,
                if (granted) getString(R.string.shizuku_permission_granted) else getString(R.string.shizuku_permission_denied),
                Toast.LENGTH_SHORT,
            ).show()
            ShizukuPermissionBridge.onResult?.invoke(granted)
            ShizukuPermissionBridge.onResult = null
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(requestListener)
        super.onDestroy()
    }

    private companion object {
        const val TAG = "FlowPilotMainActivity"
        const val NFC_READER_FLAGS =
            NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_NFC_BARCODE or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
    }
}
