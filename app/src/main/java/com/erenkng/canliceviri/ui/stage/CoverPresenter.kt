package com.erenkng.canliceviri.ui.stage

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.window.area.WindowAreaCapability.Operation.Companion.OPERATION_PRESENT_ON_AREA
import androidx.window.area.WindowAreaCapability.Status.Companion.WINDOW_AREA_STATUS_ACTIVE
import androidx.window.area.WindowAreaCapability.Status.Companion.WINDOW_AREA_STATUS_AVAILABLE
import androidx.window.area.WindowAreaController
import androidx.window.area.WindowAreaInfo
import androidx.window.area.WindowAreaPresentationSessionCallback
import androidx.window.area.WindowAreaSessionPresenter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/** Telefon açıkken arka kapaktaki ekrana da görüntü verir. Üretici izin vermiyorsa düğmesi hiç görünmez. */
class CoverPresenter(private val activity: ComponentActivity, private val content: @Composable () -> Unit) {
    private val controller = WindowAreaController.getOrCreate()
    private var area: WindowAreaInfo? = null
    private var session: WindowAreaSessionPresenter? = null

    val state: Flow<CoverState> = controller.windowAreaInfos
        .onEach { infos -> area = infos.firstOrNull { it.type == WindowAreaInfo.Type.TYPE_REAR_FACING } }
        .map {
            when (area?.getCapability(OPERATION_PRESENT_ON_AREA)?.status) {
                WINDOW_AREA_STATUS_AVAILABLE -> CoverState.Available
                WINDOW_AREA_STATUS_ACTIVE -> CoverState.Active
                else -> CoverState.Unsupported
            }
        }
        .catch { emit(CoverState.Unsupported) }

    fun toggle() {
        session?.let {
            it.close()
            return
        }
        val token = area?.token ?: return
        controller.presentContentOnWindowArea(token, activity, activity.mainExecutor, object : WindowAreaPresentationSessionCallback {
            override fun onSessionStarted(session: WindowAreaSessionPresenter) {
                this@CoverPresenter.session = session
                session.setContentView(view(session.context))
            }

            override fun onSessionEnded(t: Throwable?) {
                session = null
            }

            override fun onContainerVisibilityChanged(isVisible: Boolean) = Unit
        })
    }

    fun close() {
        session?.close()
        session = null
    }

    private fun view(context: Context): View = ComposeView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        setViewTreeLifecycleOwner(activity)
        setViewTreeViewModelStoreOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setContent(content)
    }
}
