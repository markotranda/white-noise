package io.github.markotranda.whitenoise

import android.app.Activity
import android.os.Bundle
import android.view.WindowInsets
import android.widget.FrameLayout

/** The only screen (S-0001). For now an empty navy screen; the controls come later. */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply {
            id = R.id.root
            setBackgroundColor(getColor(R.color.background))
            // Edge-to-edge is enforced from targetSdk 35: the window draws behind the system bars,
            // and the content keeps clear of them (and of a display cutout) by padding itself.
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
    }
}
