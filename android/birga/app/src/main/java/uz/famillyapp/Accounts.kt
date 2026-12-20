package uz.famillyapp

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import uz.famillyapp.child.Store
import uz.famillyapp.parent.Session

/**
 * The profile button at the top right of the home screens and the menu it opens, as in Telegram:
 * who this is now, the accounts and parts to switch to in one tap (the parent, the grandparent's
 * view, each child, the family's other adults), then Profil, Koʻrinish va til and the rest.
 * Until 0.13 the switch was a bar across the top of the home screens (Dev.bar).
 *
 * A family's phone sees its own account and its children's pages; switching to another person's
 * account or making this phone a child's is the developer's mode only (Dev.on), as before.
 */
object Accounts {
    /** One line of the menu. [current] = where the phone is now: a check mark, no tap. */
    class Entry(
        val title: String,
        val hint: String,
        val letter: String,
        val tint: Int,
        val current: Boolean = false,
        val icon: Int = 0,
        val onTap: () -> Unit = {},
    )

    /** The round profile button: the first letter of the name on its tint (an icon without a name). */
    fun button(activity: Activity, name: String, tint: Int = R.color.brand_tint, onTap: () -> Unit): View {
        val size = Ui.dp(activity, 44)
        val view: View = if (name.isBlank()) {
            ImageView(activity).apply {
                setImageResource(R.drawable.ic_person)
                imageTintList = ColorStateList.valueOf(activity.getColor(R.color.brand_text))
                scaleType = ImageView.ScaleType.CENTER
            }
        } else {
            Ui.label(activity, name.trim().take(1).uppercase(), 18f, R.color.brand_text, heading = true, weight = 700).apply {
                gravity = Gravity.CENTER
            }
        }
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(activity.getColor(tint))
        }
        view.contentDescription = tr("Profil va hisob almashtirish")
        view.layoutParams = LinearLayout.LayoutParams(size, size).apply { leftMargin = Ui.dp(activity, 12) }
        Ui.tap(view, 22) { onTap() }
        return view
    }

    /**
     * The menu from the bottom of the screen: [who] and [line] at the top, then [switches] under
     * "Hisob almashtirish" and [more] (settings) under a line.
     */
    fun sheet(activity: Activity, who: String, line: String, switches: List<Entry>, more: List<Entry>) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(activity, 20), Ui.dp(activity, 10), Ui.dp(activity, 20), Ui.dp(activity, 24))
        }
        // The handle, as on every sheet that comes from the bottom.
        column.addView(View(activity).apply { background = Ui.rounded(activity, R.color.line, 3) },
            LinearLayout.LayoutParams(Ui.dp(activity, 40), Ui.dp(activity, 5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = Ui.dp(activity, 16)
            })
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(letter(activity, who, R.color.brand_tint, 56))
        val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(activity, who.ifBlank { tr("Birga") }, 20f, heading = true, weight = 700))
        if (line.isNotEmpty()) words.addView(Ui.label(activity, line, 14f, R.color.text_second))
        head.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(activity, 14) })
        column.addView(head)
        column.addView(Ui.gap(activity, 16))

        fun add(entry: Entry) {
            column.addView(row(activity, entry) {
                dialog.dismiss()
                entry.onTap()
            })
        }
        if (switches.isNotEmpty()) {
            column.addView(caption(activity, tr("Hisob almashtirish")))
            switches.forEach { add(it) }
        }
        if (more.isNotEmpty()) {
            column.addView(View(activity).apply { setBackgroundColor(activity.getColor(R.color.line)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)).apply {
                    topMargin = Ui.dp(activity, 8)
                    bottomMargin = Ui.dp(activity, 8)
                })
            more.forEach { add(it) }
        }
        val scroll = ScrollView(activity).apply {
            addView(column)
            background = GradientDrawable().apply {
                val r = Ui.dp(activity, 24).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setColor(activity.getColor(R.color.card))
            }
        }
        dialog.setContentView(scroll)
        dialog.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setGravity(Gravity.BOTTOM)
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            window.attributes = window.attributes.apply { windowAnimations = android.R.style.Animation_InputMethod }
        }
        dialog.show()
    }

    private fun caption(activity: Activity, value: String): TextView =
        Ui.label(activity, value.uppercase(), 13f, R.color.text_second, weight = 700).apply {
            letterSpacing = 0.04f
            setPadding(Ui.dp(activity, 4), Ui.dp(activity, 4), 0, Ui.dp(activity, 6))
        }

    private fun letter(activity: Activity, name: String, tint: Int, sizeDp: Int): TextView =
        Ui.label(activity, name.trim().take(1).uppercase().ifEmpty { "B" }, sizeDp * 0.4f, R.color.text, heading = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(activity.getColor(tint))
            }
            layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, sizeDp), Ui.dp(activity, sizeDp))
        }

    private fun row(activity: Activity, entry: Entry, onTap: () -> Unit): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(activity, 60)
            setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6), Ui.dp(activity, 6))
            if (entry.current) background = Ui.rounded(activity, R.color.brand_tint, 14)
            contentDescription = listOf(entry.title, entry.hint, if (entry.current) tr("hozir shu") else "").filter { it.isNotEmpty() }.joinToString(". ")
        }
        if (entry.icon != 0) {
            row.addView(ImageView(activity).apply {
                setImageResource(entry.icon)
                imageTintList = ColorStateList.valueOf(activity.getColor(R.color.text))
                val inset = Ui.dp(activity, 9)
                setPadding(inset, inset, inset, inset)
                background = Ui.rounded(activity, entry.tint, 12)
            }, LinearLayout.LayoutParams(Ui.dp(activity, 40), Ui.dp(activity, 40)))
        } else {
            row.addView(letter(activity, entry.letter, entry.tint, 40))
        }
        val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(activity, entry.title, 16f, weight = 600))
        if (entry.hint.isNotEmpty()) words.addView(Ui.label(activity, entry.hint, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(activity, 12) })
        if (entry.current) {
            row.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(activity.getColor(R.color.brand_text))
            }, LinearLayout.LayoutParams(Ui.dp(activity, 24), Ui.dp(activity, 24)))
        } else {
            Ui.tap(row, 14) { onTap() }
        }
        return row
    }

    // --- What each part shows ------------------------------------------------------------------

    private fun open(activity: Activity, screen: Class<*>, vararg extras: Pair<String, String>) {
        val intent = Intent(activity, screen)
        for ((key, value) in extras) intent.putExtra(key, value)
        activity.startActivity(intent)
    }

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).map { array.getJSONObject(it) }

    /** "Buvi-bobo" or "Ota-ona", as the family's role says. */
    private fun roleName(role: String): String = if (role == "guardian") tr("Buvi-bobo") else tr("Ota-ona")

    /**
     * From the parent part's home. [me] = the signed-in adult (me/), [family] = the family on the
     * screen (families/), [extras] = what Profil and the other screens are opened with.
     */
    fun parentMenu(activity: Activity, me: JSONObject?, family: JSONObject?, extras: List<Pair<String, String>>) {
        val dev = Dev.on(activity)
        val myId = me?.optString("id").orEmpty()
        val myName = me?.optString("full_name").orEmpty().trim()
        val myPhone = me?.optString("phone").orEmpty()
        val role = family?.optString("role").orEmpty()
        val guardianView = Dev.guardianView(activity) && role == "parent"
        val nowRole = if (guardianView) "guardian" else role
        val switches = ArrayList<Entry>()
        switches.add(Entry(
            myName.ifEmpty { roleName(role) },
            listOf(roleName(role), DevAccounts.shown(myPhone)).filter { it.isNotEmpty() }.joinToString(" · "),
            myName, R.color.brand_tint, current = !guardianView,
        ) { Dev.asParent(activity) })
        if (dev && role == "parent") {
            switches.add(Entry(tr("Buvi-bobo koʻrinishi"), tr("Shu hisob, faqat koʻrish: oʻzgartirish tugmalari yoʻq"), tr("Buvi-bobo"),
                R.color.violet_tint, current = guardianView) { Dev.asGuardianView(activity) })
        }
        // The family's other adults: grandmother, grandfather, the other parent (developer's mode).
        if (dev) {
            for (member in objects(family?.optJSONArray("members"))) {
                if (member.optString("user_id") == myId) continue
                val name = member.optString("full_name").ifBlank { DevAccounts.shown(member.optString("phone")) }
                switches.add(Entry(name, listOf(roleName(member.optString("role")), DevAccounts.shown(member.optString("phone"))).joinToString(" · "),
                    name, R.color.saffron_tint) { Dev.asAdult(activity, member.optString("phone")) })
            }
        }
        // The children: in the developer's mode this phone becomes the child's; else the child's page.
        val pairedAs = if (Store.status(activity) == Store.ACTIVE) Store.childName(activity) else ""
        for ((index, child) in objects(family?.optJSONArray("children")).withIndex()) {
            val name = child.optString("name")
            val id = child.optString("id")
            val tint = Ui.avatarColor((index + 1) % Ui.AVATAR_COLORS.size)
            if (dev) {
                val here = pairedAs.isNotEmpty() && pairedAs == name
                switches.add(Entry(tr("Bola: {0}", name),
                    if (here) tr("Bola qismini ochish: shu telefon {0}ning telefoni", name) else tr("Shu telefonni {0}ning telefoni qilib koʻrish", name),
                    name, tint) {
                    if (here) {
                        Dev.asChild(activity, id, name)
                    } else {
                        AlertDialog.Builder(activity)
                            .setMessage(tr("Bu telefon «{0}»ning telefoni sifatida ulanadi. Unga qoʻyilgan limit, qulf va yopiq ilovalar shu telefonga ham taʼsir qiladi.", name))
                            .setPositiveButton(tr("Ulash")) { _, _ -> Dev.asChild(activity, id, name) }
                            .setNegativeButton(tr("Bekor qilish"), null)
                            .show()
                    }
                })
            } else {
                switches.add(Entry(name, tr("Farzandingiz sahifasi"), name, tint) {
                    open(activity, uz.famillyapp.parent.ChildActivity::class.java, *extras.toTypedArray(),
                        "child" to id, "parent" to if (role == "parent" && !guardianView) "1" else "0")
                })
            }
        }
        val more = ArrayList<Entry>()
        more.add(Entry(tr("Profil"), tr("Ism, raqam, bildirishnomalar, chiqish"), "", R.color.brand_tint, icon = R.drawable.ic_person) {
            open(activity, uz.famillyapp.parent.ProfileActivity::class.java, *extras.toTypedArray(), "tab" to "1")
        })
        if (family != null) {
            more.add(Entry(tr("Oila"), tr("Oila aʼzolari va taklif"), "", R.color.teal_tint, icon = R.drawable.ic_family) {
                open(activity, uz.famillyapp.parent.FamilyActivity::class.java, *extras.toTypedArray(), "tab" to "1")
            })
        }
        more.add(Entry(tr("Koʻrinish va til"), "${Look.name(Look.mode(activity))} · ${Lang.name(Lang.chosen(activity))}", "", R.color.saffron_tint, icon = R.drawable.ic_dark) {
            open(activity, uz.famillyapp.parent.LookActivity::class.java)
        })
        if (dev) {
            more.add(Entry(tr("Sinov rejimi"), tr("Sinov oilasi va boshqa hisoblar"), "", R.color.violet_tint, icon = R.drawable.ic_switch) { Dev.open(activity) })
        }
        val line = listOfNotNull(
            family?.optString("name")?.takeIf { it.isNotEmpty() },
            roleName(nowRole).takeIf { family != null },
        ).joinToString(" · ")
        sheet(activity, myName.ifEmpty { roleName(role) }, line, switches, more)
    }

    /**
     * From the child part's home: this child now; in the developer's mode also the parent, the
     * grandparent's view and the family's other children (read with the parent's account).
     */
    fun childMenu(activity: Activity) {
        val name = Store.childName(activity)
        val switches = ArrayList<Entry>()
        switches.add(Entry(name.ifEmpty { tr("Bola") }, tr("Bola qismi · shu telefon"), name, R.color.saffron_tint, current = true))
        val more = ArrayList<Entry>()
        if (Dev.on(activity)) {
            if (Session.signedIn(activity)) {
                switches.add(Entry(tr("Ota-ona"), tr("Ota-ona qismi: hamma narsani boshqaradi"), tr("Ota-ona"), R.color.brand_tint) { Dev.asParent(activity) })
                switches.add(Entry(tr("Buvi-bobo koʻrinishi"), tr("Faqat koʻrish"), tr("Buvi-bobo"), R.color.violet_tint) { Dev.asGuardianView(activity) })
            }
            more.add(Entry(tr("Sinov rejimi"), tr("Boshqa bola, sinov oilasi va hisoblar"), "", R.color.violet_tint, icon = R.drawable.ic_switch) { Dev.open(activity) })
        }
        more.add(Entry(tr("Til"), Lang.name(Lang.chosen(activity)), "", R.color.teal_tint, icon = R.drawable.ic_language) { pickLanguage(activity) })
        more.add(Entry(tr("Koʻrinish"), Look.name(Look.mode(activity)), "", R.color.saffron_tint, icon = R.drawable.ic_dark) { pickLook(activity) })
        sheet(activity, name.ifEmpty { tr("Bola") }, Store.getString(activity, "family_name"), switches, more)
    }

    /** The app's language on this phone: the app opens again from its first screen in it. */
    fun pickLanguage(activity: Activity) {
        val langs = L.ALL
        val current = langs.indexOf(Lang.chosen(activity))
        AlertDialog.Builder(activity)
            .setTitle(tr("Til"))
            .setSingleChoiceItems(langs.map { Lang.name(it) }.toTypedArray(), current) { dialog, which ->
                dialog.dismiss()
                if (which != current) Lang.change(activity, langs[which])
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    /** Light, dark or as the phone is set, on this phone: the screen is drawn again in it. */
    fun pickLook(activity: Activity) {
        val modes = listOf(Look.LIGHT, Look.DARK, Look.SYSTEM)
        val current = modes.indexOf(Look.mode(activity))
        AlertDialog.Builder(activity)
            .setTitle(tr("Koʻrinish"))
            .setSingleChoiceItems(modes.map { Look.name(it) }.toTypedArray(), current) { dialog, which ->
                dialog.dismiss()
                if (which != current) {
                    Look.set(activity, modes[which])
                    activity.recreate()
                }
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }
}
