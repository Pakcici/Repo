package com.touchmapper

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var st: TextView
    private val listener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { refresh() }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(48, 96, 48, 48)
        st = TextView(this)
        st.textSize = 16f
        l.addView(st)
        fun btn(t: String, f: () -> Unit) {
            val x = Button(this)
            x.text = t
            x.setOnClickListener { f() }
            l.addView(x)
        }
        btn("1. Izin tampil di atas app lain") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("2. Minta izin Shizuku") {
            try { Shizuku.requestPermission(1) } catch (e: Throwable) { toast("Shizuku belum aktif") }
        }
        btn("3. Mulai overlay") { start() }
        btn("Hentikan overlay") { stopService(Intent(this, OverlayService::class.java)) }
        val sv = ScrollView(this)
        sv.addView(l)
        setContentView(sv)
        Shizuku.addRequestPermissionResultListener(listener)
    }

    override fun onResume() { super.onResume(); refresh() }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(listener)
        super.onDestroy()
    }

    private fun refresh() {
        val ov = Settings.canDrawOverlays(this)
        val sh = try {
            when {
                !Shizuku.pingBinder() -> "belum jalan"
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> "OK"
                else -> "belum diizinkan"
            }
        } catch (e: Throwable) { "belum jalan" }
        st.text = "Overlay: " + (if (ov) "OK" else "belum") + "\nShizuku: " + sh
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) { toast("Izin overlay belum aktif"); return }
        startForegroundService(Intent(this, OverlayService::class.java))
        toast("Overlay jalan. Tekan Home, lalu buka game.")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
