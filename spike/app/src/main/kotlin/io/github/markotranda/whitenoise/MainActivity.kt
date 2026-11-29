package io.github.markotranda.whitenoise

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Plain platform Views, no AppCompat/Material: the size baseline. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(0x10, 0x18, 0x2a))
        }
        root.addView(TextView(this).apply { text = "Pink"; setTextColor(Color.rgb(0x9f, 0xb8, 0xe0)) })
        root.addView(Button(this).apply {
            text = "Play"
            setOnClickListener { startForegroundService(Intent(this@MainActivity, PlaybackService::class.java)) }
        })
        root.addView(SeekBar(this).apply { max = 99 })
        setContentView(root)
    }
}
