package com.cw.stocklocator

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.cw.stocklocator.ui.AppRoot
import com.cw.stocklocator.ui.AppViewModel
import com.cw.stocklocator.ui.theme.StockLocatorTheme

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            StockLocatorTheme {
                AppRoot(vm)
            }
        }
        handleIncoming(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    /**
     * 微信 / 企业微信「用其他应用打开 → 仓位速查」：ACTION_VIEW 携带 content://；
     * 两者的「分享到…」走 ACTION_SEND / ACTION_SEND_MULTIPLE，文件在 EXTRA_STREAM，
     * 个别版本只填 ClipData，所以两处都兜一下。
     */
    private fun handleIncoming(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW ->
                intent.data ?: intent.clipData.firstUri()

            Intent.ACTION_SEND ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData.firstUri()

            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.firstOrNull()
                    ?: intent.clipData.firstUri()

            else -> null
        }
        if (uri != null) vm.openImportUri(uri)
    }

    private fun ClipData?.firstUri(): Uri? =
        if (this != null && itemCount > 0) getItemAt(0).uri else null
}
