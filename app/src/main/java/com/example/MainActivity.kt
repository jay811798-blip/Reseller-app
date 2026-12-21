package com.example
import com.example.BuildConfig
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppDatabase
import com.example.data.repository.AuthRepository
import com.example.data.repository.VoucherRepository
import com.example.ui.navigation.HotspotVoucherNavHost
import com.example.ui.theme.HotspotVoucherTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.AuthViewModelFactory
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.DashboardViewModelFactory

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

              val database = AppDatabase.getInstance(applicationContext)
        val authRepository = AuthRepository(
            database = database,
            relayBaseUrl = BuildConfig.MIKROTIK_RELAY_BASE_URL
        )
        val voucherRepository = VoucherRepository(
            database = database,
            relayBaseUrlOverride = BuildConfig.MIKROTIK_RELAY_BASE_URL
        )
        val authFactory = AuthViewModelFactory(authRepository)
        val dashboardFactory = DashboardViewModelFactory(voucherRepository)

        
        setContent {
            HotspotVoucherTheme {
                val authViewModel: AuthViewModel = viewModel(factory = authFactory)
                val dashboardViewModel: DashboardViewModel = viewModel(factory = dashboardFactory)
                HotspotVoucherNavHost(
                    authViewModel = authViewModel,
                    dashboardViewModel = dashboardViewModel
                )
            }
        }
    }
}
