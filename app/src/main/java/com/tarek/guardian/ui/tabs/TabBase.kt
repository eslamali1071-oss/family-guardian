package com.tarek.guardian.ui.tabs

import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.tarek.guardian.ui.GuardianState
import com.tarek.guardian.ui.MainActivity

/**
 * Shared plumbing for the four tabs.
 *
 * Each tab subscribes to [GuardianState] while it is on screen and unsubscribes
 * when it leaves, so a backgrounded tab is not re-rendering. The Firebase
 * listeners themselves live in [MainActivity] and stay attached, so switching
 * tabs never triggers a reload.
 */
abstract class TabBase : Fragment() {

    private val observer: (GuardianState.Snapshot) -> Unit = { snap ->
        // Firebase callbacks can land off the main thread.
        view?.post {
            if (!isAdded) return@post
            // A parent must not lose the whole app because one tab could not draw
            // a row. Log it loudly and leave the rest of the app usable.
            try {
                render(snap)
            } catch (e: Exception) {
                Log.e(TAG, "${this::class.java.simpleName} render failed", e)
            }
        }
    }

    /** Called whenever any part of the child's state changes. */
    abstract fun render(s: GuardianState.Snapshot)

    protected val host: MainActivity? get() = activity as? MainActivity

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GuardianState.observe(observer)
    }

    override fun onDestroyView() {
        GuardianState.stopObserving(observer)
        super.onDestroyView()
    }

    /** Package name -> the name a person recognises. */
    protected fun appLabel(pkg: String): String {
        val pm = context?.packageManager ?: return pkg
        return try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            // Normal: the child's apps are usually not installed on this phone.
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    protected fun fmt(minutes: Int) = GuardianState.formatDuration(minutes)

    /** Subtle staggered entrance glide for top-level cards, capped at 4 visible children. */
    protected fun animateCardsIn(container: ViewGroup?) {
        container ?: return
        val offsetPx = 14f * container.resources.displayMetrics.density
        val interp = FastOutSlowInInterpolator()
        var animated = 0
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            child.alpha = 0f
            child.translationY = offsetPx
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(animated * 30L)
                .setDuration(180L)
                .setInterpolator(interp)
                .start()
            animated++
            if (animated >= 4) break
        }
    }

    companion object {
        private const val TAG = "GuardianTab"
    }
}
