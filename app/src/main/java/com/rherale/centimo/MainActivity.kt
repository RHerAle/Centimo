package com.rherale.centimo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.rherale.centimo.ui.AppNavHost
import com.rherale.centimo.ui.AppViewModel
import com.rherale.centimo.ui.theme.CentimoTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CentimoTheme {
                AppNavHost(viewModel = viewModel)
            }
        }
    }
}
