package com.example.internet_freiheit

import com.example.internet_freiheit.R
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import com.example.internet_freiheit.ui.navigation.InternetFreiheitNavHost
import com.example.internet_freiheit.ui.theme.InternetFreiheitTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var session: ParentSessionRepository

    private var isShowingRecoveryCode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // PIN, recovery code and parent settings must never appear in screenshots or the recents preview
        // (debug builds excepted, see R.bool.secure_windows).
        if (resources.getBoolean(R.bool.secure_windows)) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }

        setContent {
            InternetFreiheitTheme {
                InternetFreiheitNavHost(
                    onRecoveryCodeVisibleChanged = { isShowingRecoveryCode = it },
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app closes the parent area, unless the parent opened a system screen from it
        // or briefly switched apps to save the one-time recovery code.
        if (!isChangingConfigurations && !isShowingRecoveryCode) session.onAppLeft()
    }
}
