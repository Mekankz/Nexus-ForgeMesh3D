package com.forgemesh.studio.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector

class ViewportSurfaceView(
    context: Context,
    val renderer: StudioRenderer
) : GLSurfaceView(context) {

    private var prevX = 0f
    private var prevY = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                renderer.distance = (renderer.distance / detector.scaleFactor).coerceIn(1.2f, 9.0f)
                return true
            }
        }
    )

    init {
        setEGLContextClientVersion(3)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    prevX = event.x
                    prevY = event.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - prevX
                    val dy = event.y - prevY
                    renderer.yawDeg -= dx * 0.45f
                    renderer.pitchDeg = (renderer.pitchDeg + dy * 0.35f).coerceIn(-75f, 75f)
                    prevX = event.x
                    prevY = event.y
                }
            }
        }
        return true
    }
}
