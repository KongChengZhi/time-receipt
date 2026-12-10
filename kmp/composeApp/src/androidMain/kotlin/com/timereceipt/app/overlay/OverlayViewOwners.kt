package com.timereceipt.app.overlay

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * 悬浮窗里的 Compose 宿主需要的「视图树属主」。
 *
 * 无障碍悬浮窗不是 Activity，没有 Activity 自带的
 * ViewTreeLifecycleOwner / ViewTreeSavedStateRegistryOwner / ViewTreeViewModelStoreOwner，
 * 而 Compose 在挂载时会去找这三个属主（找不到会抛
 * "Composed into the View which doesn't propagate ViewTreeLifecycleOwner!"）。
 *
 * 这里手搓一个最小属主并挂到 ComposeView 上，只服务于这块悬浮窗：
 * 窗口被移除时 [onDetach] 把生命周期推到 DESTROYED，组合随之释放。
 *
 * （与形态 1 `app/src/main/java/com/timereceipt/app/overlay/OverlayViewOwners.kt` 同源，
 * 形态 2 是独立工程，故在此重写一份；不改形态 1 的文件。）
 */
internal class OverlayViewOwners :
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    private val store = ViewModelStore()
    private val savedStateController: SavedStateRegistryController =
        SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore get() = store

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    /** 窗口挂上去：恢复状态注册表并把生命周期推到 RESUMED。 */
    fun onAttach() {
        runCatching { savedStateController.performRestore(null) }
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    /** 窗口撤掉：推 DESTROYED 并清 ViewModelStore。 */
    fun onDetach() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }
}
