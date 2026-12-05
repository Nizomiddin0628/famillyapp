package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R

import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/**
 * The door for the pairing link from the parent app's QR code. The phone's camera reads the code
 * and opens https://<server>/p/123456: either Android brings that address straight here, or the
 * browser shows the server's page, whose button opens famillyapp://pair/123456.
 *
 * It only hands the six digits to the pairing screen, which shows them and waits for a tap on
 * «Ulash». A link alone connects nothing: any web page or app can send one, so the person holding
 * the phone decides, and the parent approves the phone in the parent app as with a typed code.
 */
class LinkActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val code = intent?.data?.lastPathSegment.orEmpty()
        val connected = Store.status(this) == Store.ACTIVE
        val next = Intent(this, if (connected) MainActivity::class.java else PairActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        when {
            // A connected phone stays with its family: it is disconnected in the parent app first.
            connected -> Toast.makeText(this, tr("Bu telefon allaqachon ulangan. Boshqa oilaga ulash uchun avval ota-onaning telefonida uni uzing."), Toast.LENGTH_LONG).show()
            code.length == 6 && code.all { it in '0'..'9' } -> {
                Journal.add(this, "PAIR", "code came with a link")
                next.putExtra(PairActivity.EXTRA_CODE, code)
            }
        }
        startActivity(next)
        finish()
    }
}
