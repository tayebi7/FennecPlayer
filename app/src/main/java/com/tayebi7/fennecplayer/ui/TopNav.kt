package com.tayebi7.fennecplayer.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.tayebi7.fennecplayer.BrowseActivity
import com.tayebi7.fennecplayer.R
import com.tayebi7.fennecplayer.SettingsActivity
import com.tayebi7.fennecplayer.data.ContentType

/** شريط الأدوات العلوي: رجوع للرئيسية، بحث، إظهار التصنيفات، وتبويبي الأفلام/المسلسلات. */
object TopNav {
    fun bind(a: Activity, type: ContentType, fav: Boolean) {
        a.findViewById<View>(R.id.btnHome)?.setOnClickListener { a.finish() }
        a.findViewById<View>(R.id.btnSettingsTop)?.setOnClickListener {
            a.startActivity(Intent(a, SettingsActivity::class.java))
        }

        val box = a.findViewById<View>(R.id.searchBox)
        val et = a.findViewById<EditText>(R.id.etSearch)
        a.findViewById<View>(R.id.btnSearchToggle)?.setOnClickListener {
            if (box == null || et == null) return@setOnClickListener
            val show = box.visibility != View.VISIBLE
            box.visibility = if (show) View.VISIBLE else View.GONE
            val imm = a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            if (show) {
                et.requestFocus()
                imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
            } else {
                et.setText("")
                imm.hideSoftInputFromWindow(et.windowToken, 0)
            }
        }

        val side = a.findViewById<View>(R.id.colCategories)
        // على الهاتف تبدأ قائمة التصنيفات مخفية في الأفلام والمسلسلات لتتسع الشبكة للأغلفة
        if (side != null && type != ContentType.LIVE && !isTvDevice(a) && a.resources.configuration.screenWidthDp < 560) side.visibility = View.GONE
        a.findViewById<View>(R.id.btnCatToggle)?.setOnClickListener {
            side?.visibility = if (side?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        listOf(R.id.navMovies to ContentType.MOVIE, R.id.navSeries to ContentType.SERIES).forEach { (id, t) ->
            val v = a.findViewById<View>(id) ?: return@forEach
            v.isActivated = t == type
            v.setOnClickListener {
                if (t != type) {
                    BrowseActivity.start(a, t, fav)
                    a.finish()
                }
            }
        }
    }
}
