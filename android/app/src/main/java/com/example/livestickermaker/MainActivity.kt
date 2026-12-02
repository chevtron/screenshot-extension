package com.example.livestickermaker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.livestickermaker.ads.AdsManager
import com.example.livestickermaker.sticker.BackgroundRemover
import com.example.livestickermaker.store.Purchases
import com.example.livestickermaker.ui.AppRoot
import com.example.livestickermaker.ui.LiveStickerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AdsManager.start(this)
        Purchases.start(this)
        BackgroundRemover.prepare(this)
        setContent {
            LiveStickerTheme {
                val vm: AppViewModel = viewModel()
                AppRoot(vm)
            }
        }
    }
}
