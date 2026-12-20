package uz.famillyapp

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Every question box in the app (confirm, choose, type a name). The system's boxes have flat
 * capital-letter text buttons in the system font; these have the app's own buttons: a filled one
 * for the answer (red when it deletes or disconnects), a soft one for Bekor qilish, the app's font
 * and its light or dark colours. Used everywhere in place of AlertDialog.Builder.
 */
class Ask(context: Context) : AlertDialog.Builder(context) {
    override fun create(): AlertDialog {
        val dialog = super.create()
        // Builds the box's views now, so its buttons can be dressed before it shows. A screen that
        // sets its own OnShowListener (to check a field before closing) keeps it.
        dialog.create()
        style(dialog)
        return dialog
    }

    companion object {
        /** The answers that delete, disconnect or remove something: their button is red. */
        private fun dangerous(label: CharSequence): Boolean = label.toString() in setOf(
            tr("Oʻchirish"), tr("Uzish"), tr("Olib tashlash"), tr("Hisobni oʻchirish"), tr("Qaytarib olish"),
        )

        fun style(dialog: AlertDialog) {
            val context = dialog.context
            val dp = { value: Int -> Ui.dp(context, value) }
            dialog.window?.setBackgroundDrawable(InsetDrawable(Ui.rounded(context, R.color.card, 24), dp(16), dp(24), dp(16), dp(24)))
            val titleId = context.resources.getIdentifier("alertTitle", "id", "android")
            if (titleId != 0) dialog.findViewById<TextView>(titleId)?.apply {
                typeface = Ui.typeface(context, true, 700)
                setTextColor(context.getColor(R.color.text))
            }
            dialog.findViewById<TextView>(android.R.id.message)?.apply {
                typeface = Ui.typeface(context, false, 400)
                textSize = 16f
                setTextColor(context.getColor(R.color.text))
                setLineSpacing(0f, 1.15f)
            }
            dialog.listView?.let { list ->
                list.divider = null
                fun dress(view: View?) {
                    (view as? TextView)?.apply {
                        typeface = Ui.typeface(context, false, 500)
                        setTextColor(context.getColor(R.color.text))
                    }
                }
                for (i in 0 until list.childCount) dress(list.getChildAt(i))
                list.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
                    override fun onChildViewAdded(parent: View?, child: View?) = dress(child)
                    override fun onChildViewRemoved(parent: View?, child: View?) = Unit
                })
            }
            for (which in listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_POSITIVE)) {
                val button: Button = dialog.getButton(which) ?: continue
                if (button.text.isNullOrEmpty()) continue
                val main = which == AlertDialog.BUTTON_POSITIVE
                val red = main && dangerous(button.text)
                val fill = when {
                    red -> R.color.danger
                    main -> R.color.brand
                    else -> R.color.brand_tint
                }
                button.isAllCaps = false
                button.typeface = Ui.typeface(context, false, 600)
                button.textSize = 15f
                button.setTextColor(context.getColor(if (red) R.color.on_danger else if (main) R.color.on_brand else R.color.brand_text))
                button.stateListAnimator = null
                button.minHeight = dp(46)
                button.minimumHeight = dp(46)
                button.setPadding(dp(18), 0, dp(18), 0)
                button.background = RippleDrawable(ColorStateList.valueOf(0x33000000), Ui.rounded(context, fill, 14), null)
                (button.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
                    params.setMargins(dp(4), dp(4), dp(4), dp(4))
                    button.layoutParams = params
                }
            }
            // The row of buttons a little in from the box's edge.
            (dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.parent as? ViewGroup)?.setPadding(dp(16), dp(14), dp(16), dp(16))
        }
    }
}
