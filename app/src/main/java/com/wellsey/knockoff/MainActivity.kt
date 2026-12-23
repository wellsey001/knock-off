package com.wellsey.knockoff

import androidx.compose.foundation.layout.fillMaxSize
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Opening.play(this, savedInstanceState, R.raw.opening_knock, 0xFF12B886.toInt())
        take(intent)
        setContent {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) { KnockOffTheme {
com.wellsey.knockoff.SeasonalTheme { KnockOffUi() }
} 
            com.wellsey.knockoff.SeasonalLayer()
        }
    }
        lifecycleScope.launch {
            // Android only lets us open its install screen while we're in front
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                Store.confirm.collect { screen ->
                    if (screen != null) {
                        Store.confirm.value = null
                        startActivity(screen)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent?) {
        intent?.getStringExtra("tool")?.let { name -> Tool.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { Tools.open.value = it } }
    }

    override fun onResume() {
        super.onResume()
        Store.rescan()
        lifecycleScope.launch { Store.returnData() }
        Problems.look()
        if (System.currentTimeMillis() - Store.lastChecked.value > 30 * 60 * 1000L) Store.check(force = false)
    }
}
