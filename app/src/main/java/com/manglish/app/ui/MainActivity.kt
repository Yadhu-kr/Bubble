package com.manglish.app.ui

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.ui.screens.MainScreen
import com.manglish.app.ui.theme.ManglishTheme

class MainActivity : ComponentActivity() {

    private val preferencesRepository by lazy {
        UserPreferencesRepository(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            enableEdgeToEdge()
        } catch (e: Exception) {
            Log.w("MainActivity", "enableEdgeToEdge fallback: ${e.message}")
        }

        try {
            setContent {
                ManglishTheme {
                    MainScreen(preferencesRepository = preferencesRepository)
                }
            }
        } catch (t: Throwable) {
            Log.e("MainActivity", "Fatal error initializing MainScreen: ${t.message}", t)
        }
    }
}
