package com.zxt.keymapper

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "KeyMapper"
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(16), dp(16), dp(16), dp(32))
        val sv = ScrollView(this)
        sv.addView(content)
        setContentView(sv)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun label(s: String, size: Float = 15f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        t.setPadding(0, dp(6), 0, dp(6))
        return t
    }

    private fun button(s: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = s
        b.isAllCaps = false
        b.setOnClickListener { onClick() }
        return b
    }

    private fun reloadService() {
        KeyMapperService.instance?.reload()
    }

    private fun render() {
        content.removeAllViews()
        val svc = KeyMapperService.instance
        val (w, h) = Screen.size(this)
        val active = Store.active(this)

        content.addView(label("KeyMapper", 24f, true))
        content.addView(
            label(
                "Service: " + (if (svc != null) "ON" else "OFF (turn it on in Accessibility settings)") +
                    "\nScreen: $w x $h px   (X: 0-$w, Y: 0-$h)" +
                    "\nHotkey: ` (backtick) pauses / resumes mapping"
            )
        )
        content.addView(button("1. Enable accessibility service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        content.addView(button("2. Open visual editor (or tap the floating KM button)") {
            val s = KeyMapperService.instance
            if (s == null) toast("Enable the service first") else s.overlay.openEditor()
        })

        val sw = SwitchCompat(this)
        sw.text = "Show key markers over the game"
        sw.isChecked = Store.showMarkers(this)
        sw.setOnCheckedChangeListener { _, c ->
            Store.setShowMarkers(this, c)
            reloadService()
        }
        content.addView(sw)

        // ---- profiles ----
        content.addView(label("Profile (one per game)", 18f, true))
        val all = Store.profiles(this)
        val names = all.map { it.name }
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        spinner.setSelection(names.indexOf(active.name).coerceAtLeast(0))
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (names[pos] != Store.activeName(this@MainActivity)) {
                    Store.setActive(this@MainActivity, names[pos])
                    reloadService()
                    render()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        content.addView(spinner)

        val row1 = LinearLayout(this)
        row1.orientation = LinearLayout.HORIZONTAL
        row1.addView(button("New") { askName("New profile name", "") { n -> newProfile(n) } })
        row1.addView(button("Rename") { askName("Rename profile", active.name) { n -> renameProfile(active, n) } })
        row1.addView(button("Delete") { deleteProfile(active) })
        content.addView(row1)

        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        row2.addView(button("Copy JSON") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("KeyMapper profile", active.toJson().toString(2)))
            toast("Profile copied")
        })
        row2.addView(button("Paste JSON") { pasteProfile() })
        content.addView(row2)

        // ---- mappings ----
        content.addView(label("Buttons in \"" + active.name + "\"", 18f, true))
        if (active.mappings.isEmpty()) {
            content.addView(label("Nothing yet. Open the visual editor and add buttons."))
        }
        for (m in active.mappings) {
            val keys = if (m.type == MType.JOYSTICK)
                "${Keys.name(m.up)}/${Keys.name(m.down)}/${Keys.name(m.left)}/${Keys.name(m.right)}"
            else Keys.name(m.key)
            val extra = when (m.type) {
                MType.JOYSTICK -> "  r=${m.size.toInt()}"
                MType.RAPID -> "  ${m.interval}ms"
                else -> ""
            }
            val t = label("${m.type}   $keys   X ${m.x.toInt()}  Y ${m.y.toInt()}$extra", 15f)
            t.setBackgroundColor(0x11888888)
            t.setPadding(dp(10), dp(12), dp(10), dp(12))
            t.setOnClickListener { editMapping(m, active) }
            content.addView(t)
        }
        content.addView(label("Tip: tap a row to type exact X / Y values.", 13f))
        content.addView(label("Note: coordinates are for the screen orientation you used when placing buttons. Make a separate profile for portrait vs landscape.", 13f))
        content.addView(label("Warning: some games detect injected touches and may ban accounts. Use at your own risk.", 13f))
    }

    private fun askName(title: String, initial: String, onOk: (String) -> Unit) {
        val e = EditText(this)
        e.setText(initial)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(e)
            .setPositiveButton("OK") { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty()) onOk(n)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun newProfile(n: String) {
        val all = Store.profiles(this)
        if (all.any { it.name == n }) { toast("Name already used"); return }
        all.add(Profile(n))
        Store.saveProfiles(this, all)
        Store.setActive(this, n)
        reloadService()
        render()
    }

    private fun renameProfile(p: Profile, n: String) {
        val all = Store.profiles(this)
        if (all.any { it.name == n }) { toast("Name already used"); return }
        val target = all.firstOrNull { it.name == p.name } ?: return
        target.name = n
        Store.saveProfiles(this, all)
        Store.setActive(this, n)
        reloadService()
        render()
    }

    private fun deleteProfile(p: Profile) {
        val all = Store.profiles(this)
        if (all.size <= 1) { toast("Keep at least one profile"); return }
        AlertDialog.Builder(this)
            .setTitle("Delete \"" + p.name + "\"?")
            .setPositiveButton("Delete") { _, _ ->
                all.removeAll { it.name == p.name }
                Store.saveProfiles(this, all)
                Store.setActive(this, all.first().name)
                reloadService()
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pasteProfile() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            val p = Profile.fromJson(JSONObject(text))
            val all = Store.profiles(this)
            while (all.any { it.name == p.name }) p.name = p.name + " (2)"
            all.add(p)
            Store.saveProfiles(this, all)
            Store.setActive(this, p.name)
            reloadService()
            render()
            toast("Imported \"" + p.name + "\"")
        } catch (e: Exception) {
            toast("Clipboard does not hold a valid profile")
        }
    }

    private fun editMapping(m: Mapping, prof: Profile) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)

        fun field(caption: String, value: String): EditText {
            val tv = TextView(this)
            tv.text = caption
            val e = EditText(this)
            e.setText(value)
            e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            box.addView(tv)
            box.addView(e)
            return e
        }

        val ex = field("X (px)", m.x.toInt().toString())
        val ey = field("Y (px)", m.y.toInt().toString())
        val ep: EditText? = when (m.type) {
            MType.JOYSTICK -> field("Joystick radius (px)", m.size.toInt().toString())
            MType.RAPID -> field("Tap interval (ms)", m.interval.toString())
            else -> null
        }

        AlertDialog.Builder(this)
            .setTitle("${m.type} button")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                m.x = ex.text.toString().toFloatOrNull() ?: m.x
                m.y = ey.text.toString().toFloatOrNull() ?: m.y
                if (ep != null) {
                    val v = ep.text.toString().toFloatOrNull()
                    if (v != null) {
                        if (m.type == MType.JOYSTICK) m.size = v.coerceIn(60f, 500f)
                        else m.interval = v.toLong().coerceIn(60L, 1000L)
                    }
                }
                Store.saveProfile(this, prof)
                reloadService()
                render()
            }
            .setNeutralButton("Delete") { _, _ ->
                prof.mappings.remove(m)
                Store.saveProfile(this, prof)
                reloadService()
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
