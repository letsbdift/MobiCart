package com.mobicart

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.mobicart.ui.navigation.MobiCartAppRoot
import com.mobicart.ui.theme.MobiCartTheme
import com.mobicart.util.GeminiModelManager
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GeminiModelManager.syncModelsOnStartup(this)
        setContent {
            MobiCartTheme {
                MobiCartAppRoot()
            }
        }
    }
}
