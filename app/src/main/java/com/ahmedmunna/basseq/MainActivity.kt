package com.ahmedmunna.basseq

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.ahmedmunna.basseq.ui.BassEqTheme
import com.ahmedmunna.basseq.ui.EqScreen
import kotlinx.coroutines.flow.update

class MainActivity : ComponentActivity() {

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            EqService.start(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EqEngine.start(this)
        requestPermissionsThenStart()
        setContent {
            BassEqTheme { EqScreen() }
        }
    }

    override fun onResume() {
        super.onResume()
        EqRepository.resumeTick.update { it + 1 }
    }

    private fun requestPermissionsThenStart() {
        val need = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) need += Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) need += Manifest.permission.BLUETOOTH_CONNECT

        if (need.isEmpty()) EqService.start(this) else permLauncher.launch(need.toTypedArray())
    }
}
