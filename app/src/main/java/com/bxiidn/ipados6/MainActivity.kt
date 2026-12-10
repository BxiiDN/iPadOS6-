package com.bxiidn.ipados6

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.core.diag.KeyTest
import com.bxiidn.ipados6.ui.AppRoot
import com.bxiidn.ipados6.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as App).graph
        setContent {
            val settings by graph.settings.state.collectAsStateWithLifecycle()
            AppTheme(settings.theme) { AppRoot(graph) }
        }
    }

    /** The volume key test on the Diagnostics page counts presses while it is armed. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && KeyTest.record(event.keyCode)) return true
        if (KeyTest.armed && (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) return true
        return super.dispatchKeyEvent(event)
    }
}
