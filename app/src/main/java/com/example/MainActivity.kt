package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.TileFinderViewModel
import com.example.ui.navigation.TileFinderApp
import com.example.ui.theme.TileFinderTheme

class MainActivity : ComponentActivity() {
    private val viewModel: TileFinderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
            TileFinderTheme(darkTheme = isDarkTheme) {
                TileFinderApp(viewModel = viewModel)
            }
        }
    }
}
