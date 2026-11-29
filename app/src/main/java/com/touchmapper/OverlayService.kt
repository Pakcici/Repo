package com.touchmapper

import android.app.*
import android.content.Intent
import android.content.res.Configuration
import android.graphics.*
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

// type: 0 = tombol, 1 = joystick, 2 = area kamera (look)
// x,y,w,h = elemen buatanmu. tx,ty = posisi kontrol ASLI di game. tr = radius joystick / sensitivitas look
class El(var type: Int, var x: Int, var y: Int, var w: Int, var h: Int,
         var tx: Int, var ty: Int, var tr: Int, var id: Int)

fun tag(e: El) = "BSL"[e.type].toString() + e.id

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private val els = mutableListOf<El>()
    private val views = mutableListOf<View>()
    private var panel: View? = null
    private var editing = true
    private var sel: El? = null
    private var sw = 0
    private var sh = 0
    private var started = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        if (started) return START_STICKY
        started = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("c", "Overlay", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "c")
            .setContentTitle("TouchMapper aktif")
            .setSmallIcon(android.R.drawable.ic_menu_edit).build())
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        load()
        editing = els.isEmpty()
        if (!Injector.ready()) Toast.makeText(this, "Shizuku belum siap: " + Injector.error, Toast.LENGTH_LONG).show()
        rebuild()
        return START_STICKY
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (started) Handler(mainLooper).postDelayed({ rebuild() }, 300)
    }

    override fun onDestroy() {
        if (started) { clearViews(); removePanel() }
        super.onDestroy()
    }

    // ---------- simpan / muat ----------
    private fun load() {
        val a = JSONArray(getSharedPreferences("p", MODE_PRIVATE).getString("l", "[]")!!)
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            els.add(El(o.getInt("t"), o.getInt("x"), o.getInt("y"), o.getInt("w"), o.getInt("h"),
                o.getInt("tx"), o.getInt("ty"), o.getInt("tr"), o.getInt("i")))
        }
    }

    private fun save() {
        val a = JSONArray()
        els.forEach {
            a.put(JSONObject().put("t", it.type).put("x", it.x).put("y", it.y).put("w", it.w)
                .put("h", it.h).put("tx", it.tx).put("ty", it.ty).put("tr", it.tr).put("i", it.id))
        }
        getSharedPreferences("p", MODE_PRIVATE).edit().putString("l", a.toString()).apply()
    }

    // ---------- window ----------
        private fun lp(w: Int, h: Int, x: Int, y: Int): WindowManager.LayoutParams {
        @Suppress("DEPRECATION")
        val f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH
        val p = WindowManager.LayoutParams(w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, f, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        p.x = x
        p.y = y
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return p
    }

    private fun add(v: View, p: WindowManager.LayoutParams) {
        try { wm.addView(v, p); views.add(v) } catch (e: Exception) { }
    }

    private fun clearViews() {
        Injector.releaseAll()
        views.forEach { try { wm.removeView(it) } catch (e: Exception) { } }
        views.clear()
    }

    private fun removePanel() {
        panel?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        panel = null
    }

    @Suppress("DEPRECATION")
    private fun rebuild() {
        clearViews()
        removePanel()
        val dm = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(dm)
        sw = dm.widthPixels
        sh = dm.heightPixels
        if (sw < sh) return // portrait: sembunyikan semua
        buildViews()
        if (editing) addPanel()
    }

    private fun buildViews() {
        for (e in els) add(ElView(e), lp(e.w, e.h, e.x - e.w / 2, e.y - e.h / 2))
        if (editing) {
            for (e in els) add(TargetView(e), lp(130, 130, e.tx - 65, e.ty - 65))
        } else {
            val b = Button(this)
            b.text = "EDIT (tahan)"
            b.textSize = 10f
            b.alpha = 0.5f
            b.setOnLongClickListener { editing = true; b.post { rebuild() }; true }
            add(b, lp(220, 90, 20, 20))
        }
    }

    private fun rebuildViews() { clearViews(); buildViews() }

    // ---------- panel edit ----------
        private fun addPanel() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundColor(Color.parseColor("#CC000000"))
        val r1 = LinearLayout(this)
        r1.orientation = LinearLayout.HORIZONTAL
        val r2 = LinearLayout(this)
        r2.orientation = LinearLayout.HORIZONTAL
        box.addView(r1)
        box.addView(r2)
        fun b(row: LinearLayout, t: String, f: () -> Unit) {
            val x = Button(this)
            x.text = t
            x.textSize = 10f
            x.isAllCaps = false
            x.minWidth = 0
            x.minimumWidth = 0
            x.setPadding(20, 0, 20, 0)
            x.setOnClickListener { f() }
            row.addView(x)
        }
        b(r1, "MAIN") { save(); editing = false; sel = null; box.post { rebuild() } }
        b(r1, "Keluar") { save(); box.post { stopSelf() } }
        b(r1, "+BTN") { newEl(0) }
        b(r1, "+STICK") { newEl(1) }
        b(r1, "+LOOK") { newEl(2) }
        b(r2, "Size+") { resize(1.15f) }
        b(r2, "Size-") { resize(0.87f) }
        b(r2, "Ring+") { ring(15) }
        b(r2, "Ring-") { ring(-15) }
        b(r2, "Hapus") { sel?.let { els.remove(it); sel = null; rebuildViews() } }
        val p = lp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, 0, 0)
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        try { wm.addView(box, p); panel = box } catch (e: Exception) { }
    }

    private fun newEl(t: Int) {
        var id = 0
        while (els.any { it.id == id }) id++
        val cx = sw / 2
        val cy = sh / 2
        val e = when (t) {
            0 -> El(0, cx, cy, 170, 170, cx + 300, cy - 200, 0, id)
            1 -> El(1, cx, cy, 340, 340, cx + 300, cy - 200, 150, id)
            else -> El(2, cx, cy, 700, 500, cx + 300, cy - 200, 150, id)
        }
        els.add(e)
        sel = e
        rebuildViews()
    }

    private fun resize(f: Float) {
        sel?.let {
            it.w = max(60, (it.w * f).toInt())
            it.h = max(60, (it.h * f).toInt())
            rebuildViews()
        }
    }

    private fun ring(d: Int) {
        sel?.let {
            if (it.type > 0) { it.tr = max(30, it.tr + d); rebuildViews() }
        }
    }

    // ---------- view elemen ----------
    private inner class ElView(val e: El) : View(this@OverlayService) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var kx = 0f; var ky = 0f
        var down = false
        var ox = 0f; var oy = 0f
        var cx = 0f; var cy = 0f; var lx = 0f; var ly = 0f
        var tgx = 0f; var tgy = 0f; var curx = 0f; var cury = 0f
        val loop = object : Runnable {
            override fun run() {
                if (!down) return
                curx += (tgx - curx) * 0.5f
                cury += (tgy - cury) * 0.5f
                Injector.move(e.id, e.tx + curx, e.ty + cury)
                postDelayed(this, 16)
            }
        }
        
        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val col = intArrayOf(Color.parseColor("#FFA726"), Color.parseColor("#26C6DA"),
                Color.parseColor("#66BB6A"))[e.type]
            val r = RectF(2f, 2f, w - 2f, h - 2f)
            p.style = Paint.Style.FILL
            p.color = col
            p.alpha = if (editing && sel === e) 200 else if (down) 150 else 70
            if (e.type == 2) c.drawRoundRect(r, 40f, 40f, p) else c.drawOval(r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 4f
            p.alpha = 220
            if (e.type == 2) c.drawRoundRect(r, 40f, 40f, p) else c.drawOval(r, p)
            if (e.type == 1) {
                p.style = Paint.Style.FILL
                p.alpha = 160
                c.drawCircle(w / 2 + kx, h / 2 + ky, w * 0.18f, p)
            }
            p.style = Paint.Style.FILL
            p.color = Color.WHITE
            p.textSize = 36f
            p.textAlign = Paint.Align.CENTER
            c.drawText(tag(e), w / 2, h / 2 + 12f, p)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            val a = ev.actionMasked
            val dn = a == MotionEvent.ACTION_DOWN
            val mv = a == MotionEvent.ACTION_MOVE
            val end = a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL
            if (editing) {
                if (dn) {
                    sel = e
                    ox = ev.rawX - e.x
                    oy = ev.rawY - e.y
                    views.forEach { it.invalidate() }
                } else if (mv) {
                    e.x = (ev.rawX - ox).toInt()
                    e.y = (ev.rawY - oy).toInt()
                    val q = layoutParams as WindowManager.LayoutParams
                    q.x = e.x - e.w / 2
                    q.y = e.y - e.h / 2
                    wm.updateViewLayout(this, q)
                }
                return true
            }
            val ex = e.tx.toFloat()
            val ey = e.ty.toFloat()
            when (e.type) {
                0 -> {
                    if (dn) { down = true; Injector.down(e.id, ex, ey) }
                    else if (end) { down = false; Injector.up(e.id) }
                }
                1 -> {
                    if (dn) {
                        down = true
                        curx = 0f; cury = 0f; tgx = 0f; tgy = 0f
                        Injector.down(e.id, ex, ey)
                        postDelayed(loop, 40)
                    }
                    if (dn || mv) {
                        var dx = ev.rawX - e.x
                        var dy = ev.rawY - e.y
                        val r = e.w / 2f
                        val d = hypot(dx, dy)
                        if (d > r) { dx *= r / d; dy *= r / d }
                        kx = dx
                        ky = dy
                        val s = e.tr / r
                        tgx = dx * s
                        tgy = dy * s
                        invalidate()
                    }
                    if (end) {
                        down = false
                        kx = 0f; ky = 0f
                        removeCallbacks(loop)
                        Injector.up(e.id)
                    }
                }
                else -> {
                    if (dn) {
                        down = true
                        cx = ex; cy = ey
                        lx = ev.rawX; ly = ev.rawY
                        Injector.down(e.id, cx, cy)
                    } else if (mv) {
                        val k = e.tr / 100f
                        cx += (ev.rawX - lx) * k
                        cy += (ev.rawY - ly) * k
                        lx = ev.rawX; ly = ev.rawY
                        if (abs(cx - ex) > 300 || abs(cy - ey) > 250) {
                            Injector.up(e.id)
                            cx = ex; cy = ey
                            Injector.down(e.id, cx, cy)
                        } else Injector.move(e.id, cx, cy)
                    } else if (end) { down = false; Injector.up(e.id) }
                }
            }
            if (dn || end) invalidate()
            return true
        }
    }

    // ---------- penanda posisi kontrol asli (hanya mode edit) ----------
    private inner class TargetView(val e: El) : View(this@OverlayService) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var ox = 0f; var oy = 0f

        override fun onDraw(c: Canvas) {
            val w = width / 2f
            val h = height / 2f
            p.style = Paint.Style.STROKE
            p.strokeWidth = 6f
            p.color = Color.RED
            c.drawCircle(w, h, w - 4f, p)
            c.drawLine(w - 15, h, w + 15, h, p)
            c.drawLine(w, h - 15, w, h + 15, p)
            p.style = Paint.Style.FILL
            p.textSize = 26f
            p.textAlign = Paint.Align.CENTER
            c.drawText(tag(e) + (if (e.type > 0) " r" + e.tr else ""), w, h + 40f, p)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sel = e
                    ox = ev.rawX - e.tx
                    oy = ev.rawY - e.ty
                    views.forEach { it.invalidate() }
                }
                MotionEvent.ACTION_MOVE -> {
                    e.tx = (ev.rawX - ox).toInt()
                    e.ty = (ev.rawY - oy).toInt()
                    val q = layoutParams as WindowManager.LayoutParams
                    q.x = e.tx - 65
                    q.y = e.ty - 65
                    wm.updateViewLayout(this, q)
                }
            }
            return true
        }
    }
}
