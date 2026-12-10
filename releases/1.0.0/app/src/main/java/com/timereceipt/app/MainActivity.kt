package com.timereceipt.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.ViewModelProvider
import com.timereceipt.app.ui.MainViewModel
import com.timereceipt.app.ui.ReceiptThemeRoot
import com.timereceipt.app.ui.TimeReceiptRoot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 主界面（T6 重写）。
 *
 * 三个 Tab：今日 / 商品 / 账单。账本由后台无障碍服务持续累加，
 * 所以界面在**可见时**每 5 秒刷新一次账本；`repeatOnLifecycle(RESUMED)`
 * 保证回到前台时立即刷新一次、后台时停止刷新。
 */
class MainActivity : ComponentActivity() {

    private lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        viewModel = ViewModelProvider(this).get(MainViewModel::class.java)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    viewModel.refresh()
                    delay(REFRESH_INTERVAL_MS)
                }
            }
        }

        setContent {
            ReceiptThemeRoot {
                TimeReceiptRoot(vm = viewModel)
            }
        }
    }

    companion object {
        /** 界面可见时的账本刷新间隔。 */
        const val REFRESH_INTERVAL_MS = 5_000L
    }
}
