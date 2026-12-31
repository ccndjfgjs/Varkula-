package com.varkula.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.varkula.app.i18n.AppLocale
import com.varkula.app.model.activeCustomTheme
import com.varkula.app.ui.AppRoot
import com.varkula.app.ui.AppViewModel
import com.varkula.app.ui.VarkulaTheme

class MainActivity : ComponentActivity() {
    /** Применяем язык интерфейса ко всему дереву до создания вьюх. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: AppViewModel = viewModel()
            val state by vm.state.collectAsState()
            VarkulaTheme(
                theme = state.settings.theme,
                followSystem = state.settings.followSystemTheme,
                customTheme = activeCustomTheme(state.settings),
            ) {
                AppRoot(vm)
            }
        }
    }
}
