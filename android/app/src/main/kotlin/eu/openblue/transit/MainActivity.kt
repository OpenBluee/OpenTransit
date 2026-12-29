package eu.openblue.transit

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import eu.openblue.transit.service.AutoDetectController
import eu.openblue.transit.service.AutoDetectService
import eu.openblue.transit.ui.main.MainScreen
import eu.openblue.transit.ui.main.TripPlannerStore
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.LocalIsEnglish
import eu.openblue.transit.ui.theme.OpenTransitTheme
import eu.openblue.transit.ui.theme.WebColors
import org.osmdroid.config.Configuration

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        AppLang.init(this)
        AutoDetectController.restoreIfEnabled(this)

        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidTileCache = cacheDir.resolve("osmdroid_tiles")
        }

        handleAutoDetectIntent(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#0F0F11")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#0F0F11"))
        )

        setContent {
            val appLang by AppLang.language.collectAsState()
            val isEnglish = AppLang.isEnglish(appLang)
            CompositionLocalProvider(LocalIsEnglish provides isEnglish) {
                OpenTransitTheme {
                    Surface(modifier = Modifier.fillMaxSize(), color = WebColors.MainBg) {
                        MainScreen()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutoDetectIntent(intent)
    }

    private fun handleAutoDetectIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(AutoDetectService.EXTRA_OPEN_EXIT_PICKER, false) == true) {
            intent.removeExtra(AutoDetectService.EXTRA_OPEN_EXIT_PICKER)
            AutoDetectController.openExitStopPicker(this)
        }
        if (intent?.getBooleanExtra(eu.openblue.transit.service.TripTrackingService.EXTRA_OPEN_CHANGE_EXIT, false) == true) {
            intent.removeExtra(eu.openblue.transit.service.TripTrackingService.EXTRA_OPEN_CHANGE_EXIT)
            eu.openblue.transit.service.TripTrackingController.openChangeExitPicker()
        }
        val uri = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && uri != null) {
            if (uri.scheme == "http" || uri.scheme == "https") {
                val tripCode = uri.getQueryParameter("trip")?.trim()
                if (!tripCode.isNullOrEmpty()) {
                    TripPlannerStore.queueDeepLinkCode(tripCode)
                }
            } else {
                eu.openblue.transit.data.SharedTicketBus.offer(uri)
            }
        } else if (intent?.action == Intent.ACTION_SEND) {
            val sharedUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (sharedUri != null) {
                eu.openblue.transit.data.SharedTicketBus.offer(sharedUri)
            }
        }
    }
}
