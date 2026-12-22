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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.varkula.app.R
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@Composable
fun BrowserScreen(vm: AppViewModel, onMenu: (() -> Unit)? = null) {
    val browser = vm.browser
    val takeover by browser.takeover.collectAsState()
    val currentUrl by browser.currentUrl.collectAsState()
    val session by produceState<GeckoSession?>(null) { value = browser.ensureStarted() }
    val scope = rememberCoroutineScope()
    var address by remember(currentUrl) { mutableStateOf(currentUrl.ifEmpty { "https://" }) }

    ScreenScaffold(title = stringResource(R.string.nav_browser), onMenu = onMenu) {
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
                    runCatching { browser.open(url) }.onFailure { vm.notice.value = it.message }
                }
            }) { Text(stringResource(R.string.browser_open)) }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.browse_self), style = MaterialTheme.typography.titleSmall)
                Text(
                    if (takeover) stringResource(R.string.browser_agent_waits)
                    else stringResource(R.string.browser_agent_can),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = takeover, onCheckedChange = { browser.takeover.value = it })
        }

        val s = session
        if (s == null) {
            CircularProgressIndicator(Modifier.padding(16.dp))
        } else {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx -> GeckoView(ctx) },
                update = { view -> view.setSession(s) },
            )
        }
    }
}
