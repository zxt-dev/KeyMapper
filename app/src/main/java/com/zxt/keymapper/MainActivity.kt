package com.zxt.keymapper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MainActivity : ComponentActivity() {

    private lateinit var vm: AppVM

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = AppVM(this)
        setContent {
            KeyMapperTheme {
                App(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        KeyMapperService.uiOpen = true
        KeyMapperService.instance?.overlay?.suspendKeyLayer(true)
        if (Store.keepAlive(this)) startKeepAlive(this)
        vm.bump()
    }

    override fun onPause() {
        super.onPause()
        KeyMapperService.uiOpen = false
        KeyMapperService.instance?.overlay?.suspendKeyLayer(false)
    }
}
