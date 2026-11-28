package com.touchmapper

import android.content.pm.PackageManager
import android.os.IBinder
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.Method

object Injector {
    var error = ""
    private var iim: Any? = null
    private var inject: Method? = null
    private val ptrs = LinkedHashMap<Int, FloatArray>()
    private var downTime = 0L

    @Synchronized
    fun ready(): Boolean {
        if (inject != null) return true
        return try {
            if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                error = "Shizuku belum jalan / belum diizinkan"
                return false
            }
            HiddenApiBypass.addHiddenApiExemptions("L")
            val binder = ShizukuBinderWrapper(SystemServiceHelper.getSystemService("input"))
            val stub = Class.forName("android.hardware.input.IInputManager\$Stub")
            iim = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            inject = Class.forName("android.hardware.input.IInputManager")
                .getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            true
        } catch (e: Throwable) {
            error = e.toString()
            false
        }
    }

    @Synchronized
    fun down(id: Int, x: Float, y: Float) {
        if (!ready()) return
        val first = ptrs.isEmpty()
        if (first) downTime = SystemClock.uptimeMillis()
        ptrs[id] = floatArrayOf(x, y)
        val idx = ptrs.keys.indexOf(id)
        send(if (first) MotionEvent.ACTION_DOWN
             else MotionEvent.ACTION_POINTER_DOWN or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
    }

    @Synchronized
    fun move(id: Int, x: Float, y: Float) {
        val p = ptrs[id] ?: return
        p[0] = x
        p[1] = y
        send(MotionEvent.ACTION_MOVE)
    }

    @Synchronized
    fun up(id: Int) {
        if (!ptrs.containsKey(id)) return
        val idx = ptrs.keys.indexOf(id)
        send(if (ptrs.size == 1) MotionEvent.ACTION_UP
             else MotionEvent.ACTION_POINTER_UP or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
        ptrs.remove(id)
    }

    @Synchronized
    fun releaseAll() {
        for (id in ptrs.keys.toList()) up(id)
    }

    private fun send(action: Int) {
        val n = ptrs.size
        val props = Array(n) { MotionEvent.PointerProperties() }
        val coords = Array(n) { MotionEvent.PointerCoords() }
        var i = 0
        for ((id, p) in ptrs) {
            props[i].id = id
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER
            coords[i].x = p[0]
            coords[i].y = p[1]
            coords[i].pressure = 1f
            coords[i].size = 1f
            i++
        }
        val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, n, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { inject!!.invoke(iim, ev, 0) } catch (e: Throwable) { error = e.toString() }
        ev.recycle()
    }
}
