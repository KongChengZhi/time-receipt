package com.timereceipt.app.platform

import android.content.Context
import android.os.Build
import com.timereceipt.app.data.RuntimeState
import com.timereceipt.app.ui.PermissionParse

/**
 * Android 服务健康端口实现（K4c androidMain）。
 *
 * - 「最后一次心跳」来自 [RuntimeState]（落盘，与正式版同一条数据通路）；
 * - 「服务当前是否连着」来自 [AndroidServiceHealthBridge]：
 *   KMP 宿主目前还没有无障碍服务（服务层不在 K4c 范围），
 *   所以这里先由桥接对象提供读数，服务落地后由服务侧写入即可，界面不用改。
 */
class AndroidServiceHealthPort(
    private val runtimeState: RuntimeState
) : ServiceHealthPort {

    override fun serviceConnected(): Boolean = AndroidServiceHealthBridge.connected

    override fun lastHeartbeatMs(): Long = runtimeState.lastHeartbeatMs

    override fun isXiaomiDevice(): Boolean =
        PermissionParse.isXiaomiFamily(Build.MANUFACTURER)
}

/**
 * 无障碍服务连接标志的桥接对象（K4c androidMain）。
 *
 * 正式版这个标志在 `service/ServiceState` 里（进程内的易失布尔）。
 * KMP 宿主这一轮还没有服务层，所以先放一个同样语义的桥接点：
 * 服务连上时 [setConnected] true，断开时 false。
 *
 * 之所以必须配「落盘的心跳」一起看：进程被系统冻结再拉起后，
 * 进程内的连接标志可能仍是 true，光看它会以为一切正常。
 */
object AndroidServiceHealthBridge {

    @Volatile
    var connected: Boolean = false
        private set

    /** 服务侧在连接 / 断开时调用。 */
    fun setConnected(value: Boolean) {
        connected = value
    }
}

/**
 * 读系统「减少动态效果」开关。
 *
 * Android = Settings.Global.ANIMATOR_DURATION_SCALE；= 0 表示用户开了「移除动画」。
 * 与正式版 MotionSpec.motionEnabled 的口径一致。
 */
fun androidMotionEnabled(context: Context): Boolean {
    val scale = runCatching {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    }.getOrDefault(1f)
    return scale > 0f
}
