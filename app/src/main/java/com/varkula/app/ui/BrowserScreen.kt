package com.varkula.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.varkula.app.R
import com.varkula.app.browser.BrowserOwner
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@Composable
fun BrowserScreen(vm: AppViewModel, onMenu: (() -> Unit)? = null) {
    val browser = vm.browser
    val owner by browser.owner.collectAsState()
    val currentUrl by browser.currentUrl.collectAsState()
    val session by produceState<GeckoSession?>(null) { value = browser.ensureStarted() }
    val scope = rememberCoroutineScope()
    var address by remember(currentUrl) { mutableStateOf(currentUrl.ifEmpty { "https://" }) }

    ScreenScaffold(title = stringResource(R.string.nav_browser), onMenu = onMenu) {
        // Ручной ввод адреса — действие пользователя: управление переходит к нему.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.browser_address)) },
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                val url = address.trim().let { if (it.startsWith("http")) it else "https://$it" }
                scope.launch {
                    runCatching { browser.userOpen(url) }.onFailure { vm.notice.value = it.message }
                }
            }) { Text(stringResource(R.string.browser_open)) }
        }

        // Владелец вкладки: «Управляет агент» / «Управляете вы» и явная кнопка перехвата или возврата.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        if (owner == BrowserOwner.AGENT) R.string.browser_owner_agent else R.string.browser_owner_user,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(
                        if (owner == BrowserOwner.AGENT) R.string.browser_agent_can else R.string.browser_owner_user_hint,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (owner == BrowserOwner.AGENT) {
                OutlinedButton(onClick = { browser.takeControl() }) {
                    Text(stringResource(R.string.browser_take_control))
                }
            } else {
                Button(onClick = { browser.giveControlToAgent() }) {
                    Text(stringResource(R.string.browser_give_agent))
                }
            }
        }

        val s = session
        if (s == null) {
            CircularProgressIndicator(Modifier.padding(16.dp))
        } else {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx -> GeckoView(ctx) },
                update = { view -> if (view.session !== s) view.setSession(s) },
                // При уходе с экрана сессия остаётся живой в BrowserController и отвязывается от вью,
                // чтобы при возврате (из чата) показать ту же открытую вкладку.
                onRelease = { view -> view.releaseSession() },
            )
        }
    }
}
