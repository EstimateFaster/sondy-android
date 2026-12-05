package sondy.fasite.bluebridge

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import sondy.fasite.bluebridge.ui.SondyAppRoot

class MainActivity : ComponentActivity() {

    private val appViewModel: SondyAppViewModel by viewModels {
        SondyAppViewModel.Factory(application as SondyApplication)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)

        val sondyApp = application as SondyApplication
        setContent {
            SondyAppRoot(
                viewModel = appViewModel,
                app = sondyApp,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW) {
            // Clear consumed intent data so configuration changes never replay a one-time handoff
            intent.data = null
            appViewModel.handleAppLinkCallback(data)
        }
    }
}
