package com.qatati.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.qatati.app.automation.AutomationService
import com.qatati.app.data.AppRepository

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AutomationService.start(applicationContext)
        val repository = AppRepository(applicationContext)
        setContent {
            QatatiApp(repo = repository)
        }
    }
}
