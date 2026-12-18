package com.varkula.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.varkula.app.ui.AppRoot
import com.varkula.app.ui.VarkulaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VarkulaTheme {
                AppRoot()
            }
        }
    }
}
