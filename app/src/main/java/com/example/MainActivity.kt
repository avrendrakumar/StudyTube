package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.example.data.auth.GoogleYouTubeAuthManager
import com.example.ui.StudyTubeApp
import com.example.viewmodel.StudyTubeViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: StudyTubeViewModel by viewModels()

    private val googleAuthLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onPlayServicesAuthResult(
            activity = this,
            resultCode = result.resultCode,
            data = result.data,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleOAuthIntentIfPresent(intent)

        setContent {
            StudyTubeApp(
                viewModel = viewModel,
                onRequestYouTubeSignIn = {
                    viewModel.startYouTubeSignIn(
                        activity = this,
                        onResolutionRequired = { request ->
                            googleAuthLauncher.launch(request)
                        },
                    )
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntentIfPresent(intent)
    }

    private fun handleOAuthIntentIfPresent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.toString().startsWith(GoogleYouTubeAuthManager.OAUTH_REDIRECT_URI)) {
            viewModel.handleOAuthRedirectUri(data)
        }
    }
}
