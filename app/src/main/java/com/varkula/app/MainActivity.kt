package com.varkula.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.varkula.app.i18n.AppLocale
import com.varkula.app.ui.AppRoot
import com.varkula.app.ui.VarkulaTheme

class MainActivity : ComponentActivity() {
    /** Применяем язык интерфейса ко всему дереву до создания вьюх. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VarkulaTheme {
                AppRoot()
            }
        }
    }
}
